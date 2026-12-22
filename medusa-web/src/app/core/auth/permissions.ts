/** The platform's permission keys, as in PlatformPermissions in medusa-core. */
export const Permissions = {
  userRead: 'platform.user.read',
  userCreate: 'platform.user.create',
  userActivate: 'platform.user.activate',
  userDeactivate: 'platform.user.deactivate',
  userAssignRoles: 'platform.user.assign-roles',
  roleRead: 'platform.role.read',
  moduleRead: 'platform.module.read',
  moduleActivate: 'platform.module.activate',
  moduleDeactivate: 'platform.module.deactivate',
  configurationRead: 'platform.configuration.read',
  configurationUpdate: 'platform.configuration.update',
  metadataRead: 'platform.metadata.read',
  metadataManage: 'platform.metadata.manage',
  viewShare: 'platform.view.share',
  configurationExport: 'platform.configuration.export',
  configurationImport: 'platform.configuration.import',
} as const;
