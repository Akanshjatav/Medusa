import { FrontendModuleManifest } from '../../core/modules/frontend-module';

/** The pages of medusa-modules/medusa-rules. The IDs and keys are those in RulesModule there. */
export const RULES_MODULE: FrontendModuleManifest = {
  moduleId: 'medusa-rules',
  routes: [
    {
      routeKey: 'rules.rules',
      path: 'rules',
      title: 'Business rules',
      loadChildren: () => [
        { path: '', loadComponent: () => import('./rules').then((m) => m.BusinessRules) },
        { path: 'new', loadComponent: () => import('./rule-editor').then((m) => m.RuleEditor) },
        { path: ':id', loadComponent: () => import('./rule-editor').then((m) => m.RuleEditor) },
      ],
    },
  ],
};
