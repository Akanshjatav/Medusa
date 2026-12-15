import { FrontendModuleManifest } from './core/modules/frontend-module';
import { SAMPLE_MODULE } from './modules/sample/sample-manifest';

/**
 * The business modules compiled into this build. To add one, import its manifest and list it here.
 * Nothing in the shell needs to change.
 */
export const COMPILED_MODULES: readonly FrontendModuleManifest[] = [SAMPLE_MODULE];
