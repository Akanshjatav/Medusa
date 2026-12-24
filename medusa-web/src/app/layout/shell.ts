import { BreakpointObserver, Breakpoints } from '@angular/cdk/layout';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { MatSidenavModule } from '@angular/material/sidenav';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';
import { Permissions } from '../core/auth/permissions';
import { APP_CONFIG } from '../core/config/app-config';
import { NavigationService } from '../core/modules/navigation.service';
import { Icon, IconName } from '../core/ui/icon';

interface MenuEntry {
  readonly label: string;
  readonly url: string;
  readonly icon: IconName;
}

interface MenuGroup {
  /** Empty for the entries above the first heading. */
  readonly label: string;
  readonly entries: readonly MenuEntry[];
}

/** The frame around every page that needs a login. Module entries come from the backend. */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatMenuModule,
    MatSidenavModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
  ],
  selector: 'app-shell',
  styleUrl: './shell.scss',
  templateUrl: './shell.html',
})
export class Shell implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly navigation = inject(NavigationService);
  private readonly router = inject(Router);
  private readonly smallScreen = toSignal(
    inject(BreakpointObserver).observe([Breakpoints.XSmall, Breakpoints.Small]),
  );

  protected readonly user = this.auth.user;
  protected readonly instanceName = inject(APP_CONFIG).instanceName;
  protected readonly small = computed(() => this.smallScreen()?.matches ?? false);
  protected readonly filter = signal('');

  /**
   * The dashboard, one group for each module and then the platform's own pages, which their
   * routes protect with the same permissions. Typing in the filter keeps the entries whose own
   * label or group name contains the text.
   */
  protected readonly groups = computed<MenuGroup[]>(() => {
    const groups = new Map<string, MenuEntry[]>([
      ['', [{ label: 'Dashboard', url: '/', icon: 'dashboard' }]],
    ]);
    for (const { moduleName, label, url } of this.navigation.entries()) {
      groups.set(moduleName, [...(groups.get(moduleName) ?? []), { label, url, icon: 'apps' }]);
    }
    groups.set(
      'Administration',
      [
        {
          label: 'Users',
          url: '/admin/users',
          icon: 'users' as const,
          permission: Permissions.userRead,
        },
        {
          label: 'Roles',
          url: '/admin/roles',
          icon: 'users' as const,
          permission: Permissions.roleRead,
        },
        {
          label: 'Modules',
          url: '/admin/modules',
          icon: 'modules' as const,
          permission: Permissions.moduleRead,
        },
        {
          label: 'System health',
          url: '/admin/system-health',
          icon: 'dashboard' as const,
          permission: Permissions.systemRead,
        },
        {
          label: 'Events',
          url: '/admin/events',
          icon: 'transfer' as const,
          permission: Permissions.eventRead,
        },
        {
          label: 'Webhooks',
          url: '/admin/webhooks',
          icon: 'transfer' as const,
          permission: Permissions.webhookManage,
        },
        {
          label: 'Custom fields',
          url: '/admin/custom-fields',
          icon: 'tune' as const,
          permission: Permissions.metadataRead,
        },
        {
          label: 'Configuration transfer',
          url: '/admin/configuration-transfer',
          icon: 'transfer' as const,
          permission: this.auth.hasPermission(Permissions.configurationImport)
            ? Permissions.configurationImport
            : Permissions.configurationExport,
        },
      ].filter((entry) => this.auth.hasPermission(entry.permission)),
    );
    const text = this.filter().trim().toLowerCase();
    return Array.from(groups, ([label, entries]) => ({
      label,
      entries: label.toLowerCase().includes(text)
        ? entries
        : entries.filter((entry) => entry.label.toLowerCase().includes(text)),
    })).filter((group) => group.entries.length);
  });

  ngOnInit(): void {
    // Without the menu the rest of the page still works, so a failure is not shown.
    this.navigation.refresh().catch((error: unknown) => console.error(error));
  }

  protected logout(): void {
    this.auth.logout();
    void this.router.navigateByUrl('/login');
  }
}
