//! Synthetic candidate envelope codec. This standalone crate is not linked
//! into GraphDesk, does not own keys or enroll devices, and has no network.
//! Standard AEAD and signature libraries perform all cryptographic operations.
use chacha20poly1305::{XChaCha20Poly1305, XNonce, aead::{Aead, KeyInit, Payload}};
use ed25519_dalek::{Signature, Signer, SigningKey, VerifyingKey};

const MAGIC: &[u8;4] = b"GDS1";
const VERSION: u16 = 1;
const SUITE: u16 = 1; // Candidate XChaCha20-Poly1305 + Ed25519; not assigned for production.
const HEADER: usize = 68;
const NONCE: usize = 24;
const TAG: usize = 16;
const SIG: usize = 64;
const MAX_PAYLOAD: usize = 64*1024;
pub const MAX_WIRE_BYTES: usize = HEADER+NONCE+MAX_PAYLOAD+TAG+SIG;
const MAX_WIRE: usize = MAX_WIRE_BYTES;
const SIGN_DOMAIN: &[u8] = b"GraphDesk Sync candidate envelope v1\0";

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Scope {
    pub graph: [u8;16],
    pub device: [u8;16],
    pub epoch: u64,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Metadata {
    pub scope: Scope,
    pub batch: [u8;16],
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum EnvelopeError {
    Malformed, Unsupported, Oversized, Scope, Randomness, Authentication,
}
type Result<T> = std::result::Result<T, EnvelopeError>;

fn encode(m: Metadata, ciphertext_len: usize) -> Result<[u8;HEADER]> {
    if m.scope.epoch==0 || m.scope.graph==[0;16] ||
       m.scope.device==[0;16] || m.batch==[0;16] {
        return Err(EnvelopeError::Malformed);
    }
    if ciphertext_len<TAG || ciphertext_len>MAX_PAYLOAD+TAG {
        return Err(EnvelopeError::Oversized);
    }
    let mut out=[0;HEADER];
    out[..4].copy_from_slice(MAGIC);
    out[4..6].copy_from_slice(&VERSION.to_be_bytes());
    out[6..8].copy_from_slice(&SUITE.to_be_bytes());
    out[8..24].copy_from_slice(&m.scope.graph);
    out[24..40].copy_from_slice(&m.scope.device);
    out[40..48].copy_from_slice(&m.scope.epoch.to_be_bytes());
    out[48..64].copy_from_slice(&m.batch);
    out[64..68].copy_from_slice(&(ciphertext_len as u32).to_be_bytes());
    Ok(out)
}

fn decode(wire: &[u8]) -> Result<(Metadata, usize)> {
    if wire.len()>MAX_WIRE {return Err(EnvelopeError::Oversized);}
    if wire.len()<HEADER+NONCE+TAG+SIG || &wire[..4]!=MAGIC {
        return Err(EnvelopeError::Malformed);
    }
    if u16::from_be_bytes(wire[4..6].try_into().unwrap())!=VERSION ||
       u16::from_be_bytes(wire[6..8].try_into().unwrap())!=SUITE {
        return Err(EnvelopeError::Unsupported);
    }
    let m=Metadata {
        scope:Scope{
            graph:wire[8..24].try_into().unwrap(),
            device:wire[24..40].try_into().unwrap(),
            epoch:u64::from_be_bytes(wire[40..48].try_into().unwrap()),
        },
        batch:wire[48..64].try_into().unwrap(),
    };
    let n=u32::from_be_bytes(wire[64..68].try_into().unwrap()) as usize;
    // Fixed-width fields, one exact encoded representation, bounded length,
    // no duplicate fields, no trailing bytes or unchecked attacker allocation.
    let header=encode(m,n)?;
    if wire[..HEADER] != header || wire.len()!=HEADER+NONCE+n+SIG {
        return Err(EnvelopeError::Malformed);
    }
    Ok((m,n))
}

fn transcript(unsigned: &[u8]) -> Vec<u8> {
    let mut msg=Vec::with_capacity(SIGN_DOMAIN.len()+unsigned.len());
    msg.extend_from_slice(SIGN_DOMAIN);
    msg.extend_from_slice(unsigned);
    msg
}

/// New envelope only. A durable sender MUST store and retry the exact
/// returned bytes for the same batch ID, not call seal again on a retry.
/// Keys are borrowed, and this candidate does not own their lifecycle.
pub fn seal(meta: Metadata, graph_key: &[u8;32], signer: &SigningKey, plaintext:&[u8]) -> Result<Vec<u8>> {
    if plaintext.len()>MAX_PAYLOAD {return Err(EnvelopeError::Oversized);}
    let header=encode(meta,plaintext.len()+TAG)?;
    let mut nonce=[0u8;NONCE];
    getrandom::fill(&mut nonce).map_err(|_|EnvelopeError::Randomness)?;
    let cipher=XChaCha20Poly1305::new_from_slice(graph_key).map_err(|_|EnvelopeError::Authentication)?;
    let nonce_value=XNonce::from(nonce);
    let encrypted=cipher.encrypt(&nonce_value,Payload{msg:plaintext,aad:&header})
        .map_err(|_|EnvelopeError::Authentication)?;
    if encrypted.len()!=plaintext.len()+TAG {return Err(EnvelopeError::Authentication);}
    let mut wire=Vec::with_capacity(HEADER+NONCE+encrypted.len()+SIG);
    wire.extend_from_slice(&header);
    wire.extend_from_slice(&nonce);
    wire.extend_from_slice(&encrypted);
    let signature=signer.sign(&transcript(&wire));
    wire.extend_from_slice(&signature.to_bytes());
    Ok(wire)
}

/// The caller must obtain scope and public key from independently authenticated
/// graph/epoch/device membership, never from an unverified envelope or relay.
/// Signature verification precedes AEAD decryption and no plaintext is returned
/// on failure. Replay prevention and durable receipts belong above this codec.
fn verified_layout(wire:&[u8], expected_scope:Scope, authorized_signer:&VerifyingKey)
    -> Result<(Metadata,usize)> {
    let (meta,n)=decode(wire)?;
    if meta.scope!=expected_scope{return Err(EnvelopeError::Scope);}
    let unsigned_len=HEADER+NONCE+n;
    let signature=Signature::try_from(&wire[unsigned_len..]).map_err(|_|EnvelopeError::Malformed)?;
    authorized_signer.verify_strict(&transcript(&wire[..unsigned_len]),&signature)
        .map_err(|_|EnvelopeError::Authentication)?;
    Ok((meta,n))
}

/// A relay may verify framing, scope and the sender's authorized signature without
/// any content key. This verifies signed ciphertext, NOT AEAD or logical payload.
pub fn verify_opaque(wire:&[u8], expected_scope:Scope, authorized_signer:&VerifyingKey)
    -> Result<Metadata> {
    verified_layout(wire,expected_scope,authorized_signer).map(|(meta,_)|meta)
}

pub fn open(wire:&[u8], expected_scope:Scope, graph_key:&[u8;32], authorized_signer:&VerifyingKey)
    -> Result<(Metadata,Vec<u8>)> {
    let (meta,n)=verified_layout(wire,expected_scope,authorized_signer)?;
    let unsigned_len=HEADER+NONCE+n;
    let nonce:[u8;NONCE]=wire[HEADER..HEADER+NONCE].try_into().unwrap();
    let cipher=XChaCha20Poly1305::new_from_slice(graph_key).map_err(|_|EnvelopeError::Authentication)?;
    let decrypted=cipher.decrypt(&XNonce::from(nonce),Payload{
        msg:&wire[HEADER+NONCE..unsigned_len],aad:&wire[..HEADER],
    }).map_err(|_|EnvelopeError::Authentication)?;
    Ok((meta,decrypted))
}

#[cfg(test)]
mod tests {
    use super::*;
    const KEY:[u8;32]=[42;32]; // publicly known TEST key, never for a real graph
    const PLAINTEXT:&[u8]="Synthetic graph text · برنامه‌ریزی".as_bytes();

    fn metadata()->Metadata {
        Metadata{scope:Scope{graph:[1;16],device:[2;16],epoch:1},batch:[3;16]}
    }
    fn signing()->SigningKey { SigningKey::from_bytes(&[11;32]) }
    fn packet()->Vec<u8> { seal(metadata(),&KEY,&signing(),PLAINTEXT).unwrap() }
    fn hex(s:&str)->Vec<u8> {
        assert_eq!(s.len()%2,0);
        (0..s.len()).step_by(2).map(|i|u8::from_str_radix(&s[i..i+2],16).unwrap()).collect()
    }
    #[test]
    fn published_xchacha_aead_known_answer() {
        // draft-irtf-cfrg-xchacha-03 Appendix A.3.1, published test vector.
        let key=hex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f");
        let nonce:[u8;24]=hex("404142434445464748494a4b4c4d4e4f5051525354555657").try_into().unwrap();
        let aad=hex("50515253c0c1c2c3c4c5c6c7");
        let msg=hex(concat!("4c616469657320616e642047656e746c656d656e206f662074686520636c6173",
            "73206f66202739393a204966204920636f756c64206f6666657220796f75206f",
            "6e6c79206f6e652074697020666f7220746865206675747572652c2073756e73",
            "637265656e20776f756c642062652069742e"));
        let expected=hex(concat!("bd6d179d3e83d43b9576579493c0e939572a1700252bfaccbed2902c21396cbb",
            "731c7f1b0b4aa6440bf3a82f4eda7e39ae64c6708c54c216cb96b72e1213b452",
            "2f8c9ba40db5d945b11b69b982c1bb9e3f3fac2bc369488f76b2383565d3fff9",
            "21f9664c97637da9768812f615c68b13b52e","c0875924c1c7987947deafd8780acf49"));
        let cipher=XChaCha20Poly1305::new_from_slice(&key).unwrap();
        assert_eq!(cipher.encrypt(&XNonce::from(nonce),Payload{msg:&msg,aad:&aad}).unwrap(),expected);
        assert_eq!(cipher.decrypt(&XNonce::from(nonce),Payload{msg:&expected,aad:&aad}).unwrap(),msg);
    }
    #[test]
    fn rfc8032_ed25519_known_answer() {
        // RFC 8032 section 7.1, TEST 1, empty message.
        let secret:[u8;32]=hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60").try_into().unwrap();
        let public=hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
        let expected=hex(concat!("e5564300c360ac729086e2cc806e828a","84877f1eb8e5d974d873e06522490155",
            "5fb8821590a33bacc61e39701cf9b46b","d25bf5f0595bbe24655141438e7a100b"));
        let signer=SigningKey::from_bytes(&secret);
        assert_eq!(signer.verifying_key().to_bytes().as_slice(),public.as_slice());
        let sig=signer.sign(b"");
        assert_eq!(sig.to_bytes().as_slice(),expected.as_slice());
        assert!(signer.verifying_key().verify_strict(b"",&sig).is_ok());
    }
    #[test]
    fn unicode_roundtrip_and_immutable_retry_bytes() {
        let wire=packet();
        let retry=wire.clone(); // durable transport would reuse bytes, never re-seal
        assert_eq!(retry,wire);
        let got=open(&retry,metadata().scope,&KEY,&signing().verifying_key()).unwrap();
        assert_eq!(got,(metadata(),PLAINTEXT.to_vec()));
        assert_eq!(verify_opaque(&wire,metadata().scope,&signing().verifying_key()).unwrap(),metadata());
        assert!(!wire.windows(PLAINTEXT.len()).any(|w|w==PLAINTEXT));
        let mut next=metadata(); next.batch=[4;16];
        let wire2=seal(next,&KEY,&signing(),PLAINTEXT).unwrap();
        assert_ne!(&wire[HEADER..HEADER+NONCE],&wire2[HEADER..HEADER+NONCE]);
    }
    #[test]
    fn every_single_byte_tamper_of_valid_envelope_fails() {
        let wire=packet();
        for i in 0..wire.len() {
            let mut bad=wire.clone(); bad[i]^=1;
            assert!(open(&bad,metadata().scope,&KEY,&signing().verifying_key()).is_err(),"byte {i}");
        }
    }
    #[test]
    fn authorized_signature_is_not_aead_authentication() {
        let wire=packet();
        let mut bad=wire.clone();
        let unsigned=bad.len()-SIG;
        bad[HEADER+NONCE]^=1;
        let sig=signing().sign(&transcript(&bad[..unsigned]));
        bad[unsigned..].copy_from_slice(&sig.to_bytes());
        assert_eq!(open(&bad,metadata().scope,&KEY,&signing().verifying_key()),Err(EnvelopeError::Authentication));
        assert_eq!(open(&wire,metadata().scope,&[43;32],&signing().verifying_key()),Err(EnvelopeError::Authentication));
    }
    #[test]
    fn cross_scope_and_forged_signer_rejected() {
        let wire=packet(); let verifier=signing().verifying_key();
        let mut scope=metadata().scope; scope.graph=[8;16];
        assert_eq!(open(&wire,scope,&KEY,&verifier),Err(EnvelopeError::Scope));
        scope=metadata().scope; scope.device=[8;16];
        assert_eq!(open(&wire,scope,&KEY,&verifier),Err(EnvelopeError::Scope));
        scope=metadata().scope; scope.epoch=2;
        assert_eq!(open(&wire,scope,&KEY,&verifier),Err(EnvelopeError::Scope));
        assert_eq!(open(&wire,metadata().scope,&KEY,&SigningKey::from_bytes(&[12;32]).verifying_key()),Err(EnvelopeError::Authentication));
    }
    #[test]
    fn bounded_and_strict_framing_rejects_bad_versions_lengths_and_trailing_data() {
        let wire=packet(); let s=metadata().scope; let v=signing().verifying_key();
        for n in 0..wire.len() {assert!(open(&wire[..n],s,&KEY,&v).is_err());}
        let mut bad=wire.clone(); bad.push(0);
        assert!(open(&bad,s,&KEY,&v).is_err());
        let mut unknown=wire.clone(); unknown[5]=2;
        assert_eq!(open(&unknown,s,&KEY,&v),Err(EnvelopeError::Unsupported));
        let mut oversized=wire.clone(); oversized[64..68].copy_from_slice(&u32::MAX.to_be_bytes());
        assert_eq!(open(&oversized,s,&KEY,&v),Err(EnvelopeError::Oversized));
        assert_eq!(seal(metadata(),&KEY,&signing(),&vec![0;MAX_PAYLOAD+1]),Err(EnvelopeError::Oversized));
        assert_eq!(open(&vec![0;MAX_WIRE+1],s,&KEY,&v),Err(EnvelopeError::Oversized));
        let max=vec![7;MAX_PAYLOAD];
        let w=seal(metadata(),&KEY,&signing(),&max).unwrap();
        assert_eq!(w.len(),MAX_WIRE);
        assert_eq!(open(&w,s,&KEY,&v).unwrap().1,max);
    }
}
