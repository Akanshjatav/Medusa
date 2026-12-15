export interface LoginResponse {
  readonly accessToken: string;
  readonly tokenType: string;
  readonly expiresAt: string;
}

export interface CurrentUser {
  readonly id: string;
  readonly username: string;
  readonly email: string;
  readonly organization: { readonly id: string; readonly code: string; readonly name: string };
  readonly roles: readonly string[];
  readonly permissions: readonly string[];
}
