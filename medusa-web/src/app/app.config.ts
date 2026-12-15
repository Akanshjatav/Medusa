import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { createRoutes } from './app.routes';
import { authInterceptor } from './core/auth/auth.interceptor';
import { APP_CONFIG, AppConfig } from './core/config/app-config';
import { FRONTEND_MODULES, requireUniqueRoutes } from './core/modules/frontend-module';
import { COMPILED_MODULES } from './modules.registry';

export function createAppConfig(config: AppConfig, modules = COMPILED_MODULES): ApplicationConfig {
  requireUniqueRoutes(modules);
  return {
    providers: [
      { provide: APP_CONFIG, useValue: config },
      { provide: FRONTEND_MODULES, useValue: modules },
      provideBrowserGlobalErrorListeners(),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideRouter(createRoutes(modules), withComponentInputBinding()),
    ],
  };
}
