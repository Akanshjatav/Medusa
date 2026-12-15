import { DatePipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import { APP_CONFIG } from '../../core/config/app-config';
import { NavigationService } from '../../core/modules/navigation.service';
import { Icon } from '../../core/ui/icon';
import { ModuleApi } from '../modules/module-api';
import { UserApi } from '../users/user-api';

/**
 * The start page: a few numbers the user may see, the pages of modules that are turned on, and
 * the user's own account. A number that cannot be loaded shows a dash; the rest still works.
 */
@Component({
  imports: [DatePipe, Icon, MatButtonModule, RouterLink],
  selector: 'app-dashboard',
  styleUrl: './dashboard.scss',
  templateUrl: './dashboard.html',
})
export class Dashboard implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly users = inject(UserApi);
  private readonly moduleApi = inject(ModuleApi);

  protected readonly user = this.auth.user;
  protected readonly entries = inject(NavigationService).entries;
  protected readonly instanceName = inject(APP_CONFIG).instanceName;
  protected readonly today = new Date();
  protected readonly mayReadUsers = this.auth.hasPermission(Permissions.userRead);
  protected readonly mayCreateUser = this.auth.hasPermission(Permissions.userCreate);
  protected readonly mayReadModules = this.auth.hasPermission(Permissions.moduleRead);
  protected readonly userCount = signal<number | undefined>(undefined);
  protected readonly modules = signal<{ on: number; total: number } | undefined>(undefined);
  protected readonly modulePercent = computed(() => {
    const modules = this.modules();
    return modules?.total ? (100 * modules.on) / modules.total : 0;
  });

  ngOnInit(): void {
    if (this.mayReadUsers) {
      this.users
        .list({ page: 0, size: 1, search: '', sort: 'username', direction: 'asc' })
        .then((page) => this.userCount.set(page.totalItems), console.error);
    }
    if (this.mayReadModules) {
      this.moduleApi.list().then((modules) => {
        const installed = modules.filter((module) => module.registrationStatus === 'REGISTERED');
        this.modules.set({
          on: installed.filter((module) => module.activationStatus === 'ACTIVE').length,
          total: installed.length,
        });
      }, console.error);
    }
  }
}
