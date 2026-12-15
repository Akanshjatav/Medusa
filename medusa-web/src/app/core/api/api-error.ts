import { HttpErrorResponse } from '@angular/common/http';

/** The backend's error format (RFC 9457) with MEDUSA's own fields. */
interface ApiProblem {
  readonly detail?: string;
  readonly code?: string;
}

/** The backend's stable error code, such as INVALID_CREDENTIALS, when there is one. */
export function errorCode(error: unknown): string | undefined {
  return problem(error)?.code;
}

/** A sentence that can be shown to the user. */
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && (error.status === 0 || error.status >= 502)) {
    return 'The server cannot be reached. Please try again in a moment.';
  }
  return problem(error)?.detail ?? 'Something went wrong. Please try again.';
}

function problem(error: unknown): ApiProblem | undefined {
  return error instanceof HttpErrorResponse && typeof error.error === 'object'
    ? (error.error ?? undefined)
    : undefined;
}
