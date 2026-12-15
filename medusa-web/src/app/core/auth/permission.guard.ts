import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Keeps users away from platform pages that would only show them errors. */
export function requirePermission(permission: string): CanActivateFn {
  return () =>
    inject(AuthService).hasPermission(permission) || inject(Router).createUrlTree(['/no-access']);
}
