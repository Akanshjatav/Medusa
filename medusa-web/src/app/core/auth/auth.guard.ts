import { HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Router, UrlTree } from '@angular/router';
import { AuthService } from './auth.service';
import { TokenStore } from './token-store';

/** Sends visitors who are not logged in to the login page, and back here afterwards. */
export const requireLogin: CanActivateFn & CanActivateChildFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  try {
    return (await auth.restore()) || loginUrl(router, state.url);
  } catch (error) {
    if (error instanceof HttpErrorResponse && error.status === 401) {
      auth.logout();
      return loginUrl(router, state.url);
    }
    return router.createUrlTree(['/unavailable'], { queryParams: { returnUrl: state.url } });
  }
};

/** Skips the login page when there is still a valid token, for example after a reload. */
export const skipLoginWhenLoggedIn: CanActivateFn = (route) =>
  !inject(TokenStore).get() ||
  inject(Router).parseUrl(safeReturnUrl(route.queryParamMap.get('returnUrl')));

/** Where to go after logging in. Only paths inside this application are accepted. */
export function safeReturnUrl(value: string | null): string {
  return value && /^\/(?![/\\])/.test(value) ? value : '/';
}

/** The login page, remembering the page to return to. */
export function loginUrl(router: Router, returnUrl: string): UrlTree {
  const path = returnUrl.split('?')[0];
  return path === '/' || path === '/login'
    ? router.createUrlTree(['/login'])
    : router.createUrlTree(['/login'], { queryParams: { returnUrl } });
}
