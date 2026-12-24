import { Routes } from '@angular/router';
import { requireLogin, requirePasswordChange, skipLoginWhenLoggedIn } from './core/auth/auth.guard';
import { requireAnyPermission, requirePermission } from './core/auth/permission.guard';
import { Permissions } from './core/auth/permissions';
import { FrontendModuleManifest } from './core/modules/frontend-module';
import { requireModuleRoute } from './core/modules/module.guard';

/** The platform's own pages, plus the pages of the given modules below /apps. */
export function createRoutes(modules: readonly FrontendModuleManifest[]): Routes {
  return [
    {
      path: 'login',
      title: 'Log in | MEDUSA',
      canActivate: [skipLoginWhenLoggedIn],
      loadComponent: () => import('./features/login/login').then((m) => m.Login),
    },
    {
      path: 'choose-password',
      title: 'Choose a new password | MEDUSA',
      canActivate: [requirePasswordChange],
      loadComponent: () =>
        import('./features/account/choose-password').then((m) => m.ChoosePassword),
    },
    {
      path: 'unavailable',
      title: 'Not available | MEDUSA',
      loadComponent: () => import('./features/unavailable/unavailable').then((m) => m.Unavailable),
    },
    {
      path: '',
      canActivate: [requireLogin],
      canActivateChild: [requireLogin],
      loadComponent: () => import('./layout/shell').then((m) => m.Shell),
      children: [
        {
          path: '',
          pathMatch: 'full',
          title: 'Dashboard | MEDUSA',
          loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
        },
        {
          path: 'account/password',
          title: 'Change password | MEDUSA',
          loadComponent: () =>
            import('./features/account/change-password').then((m) => m.ChangePassword),
        },
        {
          path: 'admin/modules',
          title: 'Modules | MEDUSA',
          canActivate: [requirePermission(Permissions.moduleRead)],
          loadComponent: () => import('./features/modules/modules').then((m) => m.Modules),
        },
        {
          path: 'admin/modules/:moduleId',
          title: 'Module | MEDUSA',
          canActivate: [requirePermission(Permissions.moduleRead)],
          loadComponent: () =>
            import('./features/modules/module-detail').then((m) => m.ModuleDetail),
        },
        {
          path: 'admin/modules/:moduleId/settings',
          title: 'Module settings | MEDUSA',
          canActivate: [requirePermission(Permissions.configurationRead)],
          loadComponent: () => import('./features/settings/settings').then((m) => m.Settings),
        },
        {
          path: 'admin/custom-fields',
          title: 'Custom fields | MEDUSA',
          canActivate: [requirePermission(Permissions.metadataRead)],
          loadComponent: () =>
            import('./features/custom-fields/custom-fields').then((m) => m.CustomFields),
        },
        {
          path: 'admin/custom-fields/new',
          title: 'New custom field | MEDUSA',
          canActivate: [requirePermission(Permissions.metadataManage)],
          loadComponent: () =>
            import('./features/custom-fields/custom-field').then((m) => m.CustomFieldPage),
        },
        {
          path: 'admin/custom-fields/:id',
          title: 'Custom field | MEDUSA',
          canActivate: [requirePermission(Permissions.metadataRead)],
          loadComponent: () =>
            import('./features/custom-fields/custom-field').then((m) => m.CustomFieldPage),
        },
        {
          path: 'admin/configuration-transfer',
          title: 'Configuration transfer | MEDUSA',
          canActivate: [
            requireAnyPermission(Permissions.configurationExport, Permissions.configurationImport),
          ],
          loadComponent: () =>
            import('./features/configuration-transfer/configuration-transfer').then(
              (m) => m.ConfigurationTransfer,
            ),
        },
        {
          path: 'admin/system-health',
          title: 'System health | MEDUSA',
          canActivate: [requirePermission(Permissions.systemRead)],
          loadComponent: () =>
            import('./features/system-health/system-health').then((m) => m.SystemHealth),
        },
        {
          path: 'admin/events',
          title: 'Events | MEDUSA',
          canActivate: [requirePermission(Permissions.eventRead)],
          loadComponent: () => import('./features/events/events').then((m) => m.Events),
        },
        {
          path: 'admin/webhooks',
          title: 'Webhooks | MEDUSA',
          canActivate: [requirePermission(Permissions.webhookManage)],
          loadComponent: () => import('./features/webhooks/webhooks').then((m) => m.Webhooks),
        },
        {
          path: 'admin/webhooks/new',
          title: 'New webhook | MEDUSA',
          canActivate: [requirePermission(Permissions.webhookManage)],
          loadComponent: () => import('./features/webhooks/webhook').then((m) => m.WebhookPage),
        },
        {
          path: 'admin/webhooks/:id',
          title: 'Webhook | MEDUSA',
          canActivate: [requirePermission(Permissions.webhookManage)],
          loadComponent: () => import('./features/webhooks/webhook').then((m) => m.WebhookPage),
        },
        {
          path: 'admin/roles',
          title: 'Roles | MEDUSA',
          canActivate: [requirePermission(Permissions.roleRead)],
          loadComponent: () => import('./features/roles/roles').then((m) => m.Roles),
        },
        {
          path: 'admin/roles/new',
          title: 'New role | MEDUSA',
          canActivate: [requirePermission(Permissions.roleManage)],
          loadComponent: () => import('./features/roles/role').then((m) => m.RolePage),
        },
        {
          path: 'admin/roles/:id',
          title: 'Role | MEDUSA',
          canActivate: [requirePermission(Permissions.roleRead)],
          loadComponent: () => import('./features/roles/role').then((m) => m.RolePage),
        },
        {
          path: 'admin/users',
          title: 'Users | MEDUSA',
          canActivate: [requirePermission(Permissions.userRead)],
          loadComponent: () => import('./features/users/users').then((m) => m.Users),
        },
        {
          path: 'admin/users/new',
          title: 'New user | MEDUSA',
          canActivate: [requirePermission(Permissions.userCreate)],
          loadComponent: () => import('./features/users/new-user').then((m) => m.NewUser),
        },
        {
          path: 'admin/users/:id',
          title: 'User | MEDUSA',
          canActivate: [requirePermission(Permissions.userRead)],
          loadComponent: () => import('./features/users/user-detail').then((m) => m.UserDetail),
        },
        ...modules
          .flatMap((module) => module.routes)
          .map(({ routeKey, path, title, loadChildren }) => ({
            path: `apps/${path}`,
            title: `${title} | MEDUSA`,
            canActivateChild: [requireModuleRoute(routeKey)],
            loadChildren,
          })),
        {
          path: '**',
          title: 'Not available | MEDUSA',
          loadComponent: () => import('./features/no-access/no-access').then((m) => m.NoAccess),
        },
      ],
    },
  ];
}
