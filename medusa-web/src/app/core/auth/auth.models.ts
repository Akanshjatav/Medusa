export interface LoginResponse {
  readonly accessToken: string;
  readonly tokenType: string;
  readonly expiresAt: string;
  /** After an administrator reset: the user must choose a new password first. */
  readonly passwordChangeRequired: boolean;
}

export interface CurrentUser {
  readonly id: string;
  readonly username: string;
  readonly email: string;
  readonly organization: { readonly id: string; readonly code: string; readonly name: string };
  readonly roles: readonly string[];
  readonly permissions: readonly string[];
  /** Until a temporary password is replaced, the user has no permissions. */
  readonly passwordChangeRequired?: boolean;
}
