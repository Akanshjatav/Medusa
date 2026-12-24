import { signal } from '@angular/core';
import { ActionState } from '../../core/ui/action-state';
import { CsvFile, ReportQuery, save } from './reports-api';

/**
 * What every report page does: keep its filters, load the report when they change, and download
 * all rows as CSV. A newer load wins over an older one still on its way.
 */
export class ReportPage<T> {
  readonly report = signal<T | undefined>(undefined);
  readonly state = new ActionState();
  readonly downloading = new ActionState();
  readonly query = signal<ReportQuery>({});
  private loads = 0;

  constructor(
    private readonly load: (query: ReportQuery) => Promise<T>,
    private readonly download: (query: ReportQuery) => Promise<CsvFile>,
    initial: ReportQuery = {},
  ) {
    this.query.set(initial);
  }

  set(change: ReportQuery): void {
    this.query.set({ ...this.query(), ...change });
    void this.refresh();
  }

  async refresh(): Promise<void> {
    const load = ++this.loads;
    const query = this.query();
    await this.state.run(async () => {
      const report = await this.load(query);
      if (load === this.loads) {
        this.report.set(report);
      }
    });
  }

  async csv(): Promise<void> {
    const query = this.query();
    await this.downloading.run(async () => save(await this.download(query)));
  }
}
