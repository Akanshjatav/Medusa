import { InjectionToken, Type } from '@angular/core';
import { LoadChildrenCallback } from '@angular/router';

/** What a business module adds to this application. Listed in src/app/modules.registry.ts. */
export interface FrontendModuleManifest {
  /** The same ID as in the module's backend descriptor. */
  readonly moduleId: string;
  readonly routes: readonly FrontendModuleRoute[];
  /** Sections this module adds to other modules' pages, through their named slots. */
  readonly panels?: readonly FrontendModulePanel[];
}

/**
 * A section on another module's page, such as the suppliers of a product on Inventory's product
 * page. The page only names a slot, so it does not depend on the module that fills it.
 */
export interface FrontendModulePanel {
  /** The slot's name, such as "inventory.product". */
  readonly slot: string;
  /** Shown only while the user's menu has this entry: the module is active and they may use it. */
  readonly routeKey: string;
  /** A component with a required `recordId` input. Loaded when first shown. */
  readonly load: () => Promise<Type<unknown>>;
}

export interface FrontendModuleRoute {
  /** The same key as in the module's backend navigation. The menu entry points here. */
  readonly routeKey: string;
  /** Address below /apps, such as "sample/records". */
  readonly path: string;
  readonly title: string;
  /** Loads the page and its subpages when they are first opened. */
  readonly loadChildren: LoadChildrenCallback;
}

/** The modules compiled into this build. */
export const FRONTEND_MODULES = new InjectionToken<readonly FrontendModuleManifest[]>(
  'FRONTEND_MODULES',
);

/** Stops the application from starting when two modules claim the same route. */
export function requireUniqueRoutes(modules: readonly FrontendModuleManifest[]): void {
  const used = new Set<string>();
  for (const { moduleId, routes } of modules) {
    for (const { routeKey, path } of routes) {
      for (const value of [`key ${routeKey}`, `path ${path}`]) {
        if (used.has(value)) {
          throw new Error(`Module ${moduleId} uses a route ${value} that is already taken`);
        }
        used.add(value);
      }
    }
  }
}
