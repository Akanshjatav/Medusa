import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { NavigationService } from './navigation.service';

/**
 * Opens a module's page only while its menu entry is available, so a typed address does not get
 * past a deactivated module. It asks the backend each time, because that may have changed.
 */
export function requireModuleRoute(routeKey: string): CanActivateFn {
  return async () => {
    const navigation = inject(NavigationService);
    const router = inject(Router);
    try {
      await navigation.refresh();
    } catch {
      return router.createUrlTree(['/no-access']);
    }
    return (
      navigation.entries().some((entry) => entry.routeKey === routeKey) ||
      router.createUrlTree(['/no-access'])
    );
  };
}
