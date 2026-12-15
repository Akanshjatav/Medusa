import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injector } from '@angular/core';
import { Router } from '@angular/router';
import { tap } from 'rxjs';
import { APP_CONFIG } from '../config/app-config';
import { AuthService } from './auth.service';
import { loginUrl } from './auth.guard';
import { TokenStore } from './token-store';

/** Adds the token to calls to this instance's API, and returns to the login page when it is rejected. */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const api = `${inject(APP_CONFIG).apiBaseUrl}/api/`;
  const token = inject(TokenStore).get();
  const injector = inject(Injector);
  if (!request.url.startsWith(api) || request.url === `${api}v1/auth/login`) {
    return next(request);
  }
  return next(
    token ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request,
  ).pipe(
    tap({
      error: (error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status === 401) {
          // AuthService needs HttpClient, which needs this interceptor, so it is looked up late.
          const auth = injector.get(AuthService);
          const router = injector.get(Router);
          // While the user is still being loaded, the route guard decides where to go.
          if (auth.user()) {
            auth.logout();
            void router.navigateByUrl(loginUrl(router, router.url));
          }
        }
      },
    }),
  );
};
