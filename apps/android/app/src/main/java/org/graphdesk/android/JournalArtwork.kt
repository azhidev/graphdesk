package org.graphdesk.android

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

// Original 240×100 paths and two palettes from design/journal-prototype/seasonal-artwork.html.
// Cache only the scene/theme combinations used, not individual dates or card sizes.
private val seasonalVectors = JournalSeason.entries.associateWith { season ->
    listOf(lazy { seasonalVector(season, dark = false) }, lazy { seasonalVector(season, dark = true) })
}

private fun seasonalVector(season: JournalSeason, dark: Boolean): ImageVector {
    val rgb = when (season) {
        JournalSeason.Spring -> if (dark) intArrayOf(0x2c5245, 0x396451, 0x43735c, 0x73a089, 0xb39386, 0xccb3a0)
            else intArrayOf(0xc4e6d7, 0x9dcdb5, 0x71ac91, 0x397c64, 0xf2d5bf, 0xfff0dc)
        JournalSeason.Summer -> if (dark) intArrayOf(0x305352, 0x386364, 0x437575, 0x6b9794, 0xab915f, 0x76a3a0)
            else intArrayOf(0xbddbd8, 0x8dbdbb, 0x67a7a5, 0x3e827e, 0xe8c180, 0xdfefe1)
        JournalSeason.Autumn -> if (dark) intArrayOf(0x475743, 0x5c6349, 0x6b7052, 0xbc9071, 0xa87d54, 0xc39b6c)
            else intArrayOf(0xd5e0c2, 0xbec9a4, 0x9fa780, 0x8c644f, 0xd6a36e, 0xe9c38b)
        JournalSeason.Winter -> if (dark) intArrayOf(0x324c50, 0x48696f, 0x537980, 0x7da2aa, 0xa4bbb9, 0x8eaeb0)
            else intArrayOf(0xc5dcd9, 0xa6c5cc, 0x89afb7, 0x5a8992, 0xf2f7ed, 0xdcebe6)
    }
    fun ink(index: Int) = SolidColor(Color(0xFF000000L or rgb[index].toLong()))
    val far = ink(0)
    val mid = ink(1)
    val near = ink(2)
    val detail = ink(3)
    val light = ink(4)
    val glint = ink(5)
    val builder = ImageVector.Builder(
        defaultWidth = 240.dp,
        defaultHeight = 100.dp,
        viewportWidth = 240f,
        viewportHeight = 100f,
        autoMirror = true,
    )
    fun fill(ink: SolidColor, path: String) {
        builder.addPath(pathData = addPathNodes(path), fill = ink)
    }
    fun line(ink: SolidColor, width: Float, path: String) {
        builder.addPath(
            pathData = addPathNodes(path), stroke = ink, strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }
    when (season) {
        JournalSeason.Spring -> {
            fill(far, "M7 100 Q57 94 99 72 T179 51 Q210 50 240 34 V100Z")
            fill(mid, "M49 100 Q95 86 135 83 T240 62 V100Z")
            fill(near, "M103 100 Q151 95 179 82 T240 76 V100Z")
            line(detail, 3f, "M236 82 Q214 59 203 48 Q191 36 174 32 M206 51 Q210 39 205 31 " +
                "M197 43 Q181 46 171 43 M222 66 Q231 60 231 50 M185 37 L182 24")
            fill(detail, "M208 52 Q217 42 222 46 Q219 54 208 52Z M195 44 Q190 54 183 52 " +
                "Q186 46 195 44Z M222 68 Q207 70 206 63 Q217 61 222 68Z")
            fill(light, "M174 31 C166 33 162 25 168 22 C167 14 178 14 180 19 C187 18 190 27 184 29 C184 35 178 36 174 31Z " +
                "M202 33 C196 29 197 24 202 24 C203 18 212 19 213 25 C219 29 214 36 209 34 C207 38 202 37 202 33Z " +
                "M228 50 C220 49 223 42 227 41 C228 35 237 37 237 42 C244 45 239 53 234 51 C232 55 227 54 228 50Z " +
                "M167 45 C161 48 155 43 159 38 C158 33 165 32 168 36 C174 35 177 41 173 44 C173 48 169 49 167 45Z")
            fill(glint, "M174 23a2 2 0 1 0 4 0a2 2 0 1 0-4 0 M204 28a2 2 0 1 0 4 0a2 2 0 1 0-4 0 " +
                "M229 45a2 2 0 1 0 4 0a2 2 0 1 0-4 0 M163 39a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0")
        }
        JournalSeason.Summer -> {
            fill(light, "M156 36a23 23 0 1 1 46 0a23 23 0 1 1-46 0Z")
            fill(far, "M9 100 Q54 92 94 66 L132 48 161 59 191 64 221 52 240 56 V100Z")
            fill(mid, "M45 100 Q100 89 130 77 Q174 67 240 67 V100Z")
            fill(near, "M69 100 Q130 92 159 80 Q198 71 240 76 V100Z")
            fill(detail, "M193 100 Q222 91 240 91 V100Z M216 73 H238 L231 64 H235 L228 50 L221 64 H224Z M201 73 H214 L208 59Z")
            line(glint, 1.8f, "M161 81 H185 M174 87 H197 M133 92 H163 M197 82 H205")
        }
        JournalSeason.Autumn -> {
            fill(far, "M10 100 Q56 92 95 72 Q138 50 184 62 Q213 63 240 55 V100Z")
            fill(mid, "M43 100 Q92 85 134 86 Q184 91 240 69 V100Z")
            fill(near, "M95 100 Q144 94 169 88 Q210 76 240 80 V100Z")
            fill(light, "M174 63 C154 63 148 49 156 39 C153 27 165 19 176 21 C183 9 202 12 207 22 C221 20 231 30 227 40 C238 51 228 65 212 65Z")
            fill(glint, "M159 39 Q159 25 177 25 Q184 15 195 20 Q180 22 177 33 Q165 31 159 39Z " +
                "M207 25 Q223 27 222 38 Q213 32 204 35Z M161 73 Q148 76 142 65 Q155 65 161 73Z " +
                "M133 52 Q122 51 117 43 Q130 42 133 52Z M103 67 Q93 69 88 61 Q98 59 103 67Z")
            line(detail, 3f, "M189 88 Q193 70 190 48 M191 69 L175 54 M192 63 L208 47")
        }
        JournalSeason.Winter -> {
            fill(far, "M11 100 L83 73 125 43 153 53 188 19 240 58 V100Z")
            fill(mid, "M79 100 L150 62 188 19 240 58 V100Z")
            fill(light, "M146 63 L188 19 223 45 203 40 198 47 188 35 177 48 168 47Z M106 59 L125 43 146 50 129 51 121 57Z")
            fill(near, "M36 100 Q105 83 145 85 Q201 85 240 65 V100Z")
            fill(glint, "M66 100 Q108 90 154 92 Q202 92 240 77 V100Z")
            fill(detail, "M188 100 H214 L206 88 H211 L202 72 L193 88 H197Z M208 100 H240 L231 88 H237 L225 66 L213 88 H219Z M164 100 H184 L174 83Z")
            fill(light, "M221 74 L225 66 231 77 226 75 225 78Z M198 79 L202 72 207 81 202 79Z")
        }
    }
    return builder.build()
}

@Composable
internal fun JournalDateArtwork(season: JournalSeason, dark: Boolean, modifier: Modifier = Modifier) {
    val vector = seasonalVectors.getValue(season)[if (dark) 1 else 0].value
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier,
        alignment = Alignment.BottomEnd,
        contentScale = ContentScale.Fit,
    )
}
