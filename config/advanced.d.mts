export interface QueryConfig {
  readonly candidates_per_request: number;
  readonly auto_scan_requests: number;
  readonly results_per_page: number;
}
export function parseAdvanced(text: string): QueryConfig;
export const queryConfig: QueryConfig;
