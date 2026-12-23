import {
  DISPATCH_GOODS,
  DISPATCHES_URL,
  MovementKind,
  RETURN_GOODS,
  RETURNS_URL,
} from './order-api';

/** What differs between the dispatch and the return pages. */
export interface MovementTexts {
  readonly one: string;
  readonly many: string;
  readonly url: string;
  readonly permission: string;
  readonly searchLabel: string;
  /** What posting does to stock, after "This". */
  readonly effect: (what: string, warehouse: string) => string;
}

export const MOVEMENT_TEXTS: Record<MovementKind, MovementTexts> = {
  dispatch: {
    one: 'dispatch',
    many: 'Dispatches',
    url: DISPATCHES_URL,
    permission: DISPATCH_GOODS,
    searchLabel: 'Search number or carrier ref',
    effect: (what, warehouse) => `takes ${what} out of ${warehouse}`,
  },
  return: {
    one: 'return',
    many: 'Customer returns',
    url: RETURNS_URL,
    permission: RETURN_GOODS,
    searchLabel: 'Search number or customer ref',
    effect: (what, warehouse) => `puts ${what} back into ${warehouse}`,
  },
};
