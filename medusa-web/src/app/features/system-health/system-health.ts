import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { ActionState } from '../../core/ui/action-state';
import { PageHeader } from '../../core/ui/page-header';
import { HealthStatus, SystemHealthApi, SystemHealthReport } from './system-health-api';

const WORDS: Record<HealthStatus, string> = {
  GREEN: 'All good',
  AMBER: 'Needs a look',
  RED: 'Something is broken',
};

/** Each part of the system with a mark: green is fine, amber needs a look, red is broken. */
@Component({
  imports: [DatePipe, MatButtonModule, PageHeader, RouterLink],
  selector: 'app-system-health',
  templateUrl: './system-health.html',
  styleUrl: './system-health.scss',
})
export class SystemHealth implements OnInit {
  private readonly api = inject(SystemHealthApi);

  protected readonly report = signal<SystemHealthReport | undefined>(undefined);
  protected readonly state = new ActionState();
  protected readonly words = WORDS;

  ngOnInit(): void {
    void this.check();
  }

  protected async check(): Promise<void> {
    await this.state.run(async () => this.report.set(await this.api.check()));
  }
}
