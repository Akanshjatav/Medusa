import { FrontendModuleManifest } from './core/modules/frontend-module';
import { INVENTORY_MODULE } from './modules/inventory/inventory-manifest';
import { PLANNING_MODULE } from './modules/planning/planning-manifest';
import { PROCUREMENT_MODULE } from './modules/procurement/procurement-manifest';
import { QUALITY_MODULE } from './modules/quality/quality-manifest';
import { REPORTS_MODULE } from './modules/reports/reports-manifest';
import { RULES_MODULE } from './modules/rules/rules-manifest';
import { SALES_MODULE } from './modules/sales/sales-manifest';
import { SAMPLE_MODULE } from './modules/sample/sample-manifest';
import { SUPPLIER_MODULE } from './modules/supplier/supplier-manifest';
import { WAREHOUSE_MODULE } from './modules/warehouse/warehouse-manifest';
import { WORKFLOW_MODULE } from './modules/workflow/workflow-manifest';

/**
 * The business modules compiled into this build. To add one, import its manifest and list it here.
 * Nothing in the shell needs to change.
 */
export const COMPILED_MODULES: readonly FrontendModuleManifest[] = [
  SAMPLE_MODULE,
  WAREHOUSE_MODULE,
  INVENTORY_MODULE,
  SUPPLIER_MODULE,
  PROCUREMENT_MODULE,
  SALES_MODULE,
  QUALITY_MODULE,
  PLANNING_MODULE,
  WORKFLOW_MODULE,
  RULES_MODULE,
  REPORTS_MODULE,
];
