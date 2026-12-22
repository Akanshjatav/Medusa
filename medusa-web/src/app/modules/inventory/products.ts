import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Permissions } from '../../core/auth/permissions';
import {
  CustomFieldApi,
  CustomFieldDefinition,
  displayValue,
} from '../../core/metadata/custom-fields';
import { SaveViewData, SaveViewDialog } from '../../core/metadata/save-view-dialog';
import {
  sameSettings,
  SavedView,
  SavedViewApi,
  ViewSettings,
} from '../../core/metadata/saved-views';
import { ActionState } from '../../core/ui/action-state';
import { ConfirmDialog, ConfirmDialogData } from '../../core/ui/confirm-dialog';
import { Icon } from '../../core/ui/icon';
import { listParams, toDirection, toPage, toSort, toText } from '../../core/ui/list-query';
import { PageHeader } from '../../core/ui/page-header';
import { SearchBox } from '../../core/ui/search-box';
import {
  Category,
  InventoryApi,
  MANAGE_CATALOG,
  Page,
  PRODUCT_ENTITY,
  PRODUCT_SORTS,
  PRODUCT_STATUSES,
  ProductListItem,
  PRODUCTS_URL,
} from './inventory-api';

/** The list's key for saved views. */
export const PRODUCT_LIST = 'inventory.products';
/** Columns that may be hidden; code and name always show. Custom fields add `custom:<key>`. */
const OPTIONAL = [
  { id: 'category', label: 'Category' },
  { id: 'baseUnit', label: 'Base unit' },
  { id: 'active', label: 'Status' },
] as const;
/** In the address: no columns chosen. */
const NO_COLUMNS = '-';

/**
 * Lists the products. Page, search, status, category, sorting, columns and the chosen saved view
 * are in the address, so a link opens the same list. Custom fields marked as list columns show
 * unless the user chose other columns; phones leave custom columns out.
 */
@Component({
  imports: [
    Icon,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDividerModule,
    MatFormFieldModule,
    MatMenuModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    PageHeader,
    RouterLink,
    SearchBox,
  ],
  selector: 'app-products',
  styles: `
    .category {
      width: 16rem;
    }
    .group {
      padding: 0.5rem 1rem 0.25rem;
      color: var(--mds-muted);
      font-size: 0.75rem;
      letter-spacing: 0.04em;
      text-transform: uppercase;
    }
    .view-name {
      max-width: 16rem;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    @media (max-width: 600px) {
      .custom-column {
        display: none;
      }
    }
  `,
  templateUrl: './products.html',
})
export class Products {
  private readonly api = inject(InventoryApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly customFields = inject(CustomFieldApi);
  private readonly views = inject(SavedViewApi);

  // From the address.
  readonly page = input(0, { transform: toPage });
  readonly search = input('', { transform: toText });
  readonly status = input(undefined, { transform: toSort(PRODUCT_STATUSES) });
  readonly category = input('', { transform: toText });
  readonly sort = input(undefined, { transform: toSort(PRODUCT_SORTS) });
  readonly direction = input(undefined, { transform: toDirection });
  /** Optional columns, comma separated; absent for the usual ones. */
  readonly columns = input('', { transform: toText });
  /** The chosen saved view. */
  readonly view = input('', { transform: toText });

  protected readonly url = PRODUCTS_URL;
  protected readonly size = 20;
  protected readonly sortColumn = computed(() => this.sort() ?? 'code');
  protected readonly sortDirection = computed(() => this.direction() ?? 'asc');
  /** Every published custom field, in order. */
  protected readonly fields = signal<readonly CustomFieldDefinition[]>([]);
  /** The columns that may be shown or hidden, with their labels. */
  protected readonly optional = computed(() => [
    ...OPTIONAL,
    ...this.fields().map((field) => ({ id: `custom:${field.key}`, label: field.label })),
  ]);
  /** The optional columns shown: the address's choice, or the usual ones. */
  protected readonly chosen = computed<readonly string[]>(() => {
    const columns = this.columns();
    if (!columns) {
      return [
        ...OPTIONAL.map((column) => column.id),
        ...this.fields()
          .filter((field) => field.listColumn)
          .map((field) => `custom:${field.key}`),
      ];
    }
    return columns === NO_COLUMNS ? [] : columns.split(',');
  });
  /** Custom fields shown as columns, in their order. */
  protected readonly customColumns = computed(() =>
    this.fields().filter((field) => this.chosen().includes(`custom:${field.key}`)),
  );
  protected readonly displayedColumns = computed(() => [
    'code',
    'name',
    ...OPTIONAL.map((column) => column.id).filter(
      (id) => id !== 'active' && this.chosen().includes(id),
    ),
    ...this.customColumns().map((field) => `custom:${field.key}`),
    ...(this.chosen().includes('active') ? ['active'] : []),
  ]);
  protected readonly products = signal<Page<ProductListItem> | undefined>(undefined);
  protected readonly categories = signal<readonly Category[]>([]);
  protected readonly savedViews = signal<readonly SavedView[]>([]);
  protected readonly sharedViews = computed(() => this.savedViews().filter((view) => view.shared));
  protected readonly myViews = computed(() => this.savedViews().filter((view) => !view.shared));
  protected readonly currentView = computed(() =>
    this.savedViews().find((view) => view.id === this.view()),
  );
  /** What a view of the list as it is now would keep. */
  protected readonly settings = computed<ViewSettings>(() => {
    const settings: Record<string, string | readonly string[]> = {};
    const add = (key: string, value: string | undefined) => {
      if (value) {
        settings[key] = value;
      }
    };
    add('search', this.search());
    add('status', this.status());
    add('category', this.category());
    add('sort', this.sort());
    add('direction', this.direction());
    if (this.columns()) {
      settings['columns'] = this.chosen();
    }
    return settings;
  });
  protected readonly changed = computed(() => {
    const view = this.currentView();
    return !!view && !sameSettings(view.settings, this.settings());
  });
  protected readonly displayValue = displayValue;
  protected readonly state = new ActionState();
  protected readonly viewState = new ActionState();
  private readonly auth = inject(AuthService);
  protected readonly mayManage = this.auth.hasPermission(MANAGE_CATALOG);
  private readonly mayShare = this.auth.hasPermission(Permissions.viewShare);

  constructor() {
    effect(() => {
      const query = {
        page: this.page(),
        size: this.size,
        search: this.search(),
        status: this.status(),
        category: this.category(),
        sort: this.sortColumn(),
        direction: this.sortDirection(),
      };
      untracked(
        () => void this.state.run(async () => this.products.set(await this.api.products(query))),
      );
    });
    void this.loadCategories();
    void this.loadFields();
    void this.loadViews();
  }

  protected open(product: ProductListItem): void {
    void this.router.navigate([PRODUCTS_URL, product.id]);
  }

  protected show(change: Record<string, string | number>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: listParams(change),
      queryParamsHandling: 'merge',
    });
  }

  protected isShown(column: string): boolean {
    return this.chosen().includes(column);
  }

  protected toggleColumn(column: string): void {
    const chosen = this.isShown(column)
      ? this.chosen().filter((id) => id !== column)
      : [...this.chosen(), column];
    // The order of the list stays fixed, so only the choice is kept.
    const ordered = this.optional()
      .map((option) => option.id)
      .filter((id) => chosen.includes(id));
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { columns: ordered.length ? ordered.join(',') : NO_COLUMNS },
      queryParamsHandling: 'merge',
    });
  }

  /** Shows the list as the view keeps it; without a view, the list as it first was. */
  protected apply(view: SavedView | undefined): void {
    const settings = view?.settings ?? {};
    const text = (key: string) => (typeof settings[key] === 'string' ? settings[key] : null);
    const columns = settings['columns'];
    const known = new Set(this.optional().map((option) => option.id));
    // A column or field that has gone since the view was saved is left out.
    const kept = Array.isArray(columns) ? columns.filter((id: string) => known.has(id)) : null;
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {
        view: view?.id ?? null,
        search: text('search'),
        status: text('status'),
        category: text('category'),
        sort: text('sort'),
        direction: text('direction'),
        columns: kept ? kept.join(',') || NO_COLUMNS : null,
      },
    });
  }

  protected async saveAsNew(): Promise<void> {
    const view = await this.openDialog({
      list: PRODUCT_LIST,
      settings: this.settings(),
      mayShare: this.mayShare,
    });
    if (view) {
      await this.loadViews();
      this.show({ view: view.id, page: this.page() });
    }
  }

  protected async saveChanges(view: SavedView): Promise<void> {
    await this.viewState.run(async () => {
      await this.views.update(view.id, {
        name: view.name,
        shared: view.shared,
        settings: this.settings(),
      });
      await this.loadViews();
    });
  }

  protected async rename(view: SavedView): Promise<void> {
    const changed = await this.openDialog({
      list: PRODUCT_LIST,
      settings: view.settings,
      view,
      mayShare: this.mayShare,
    });
    if (changed) {
      await this.loadViews();
    }
  }

  protected async remove(view: SavedView): Promise<void> {
    const data: ConfirmDialogData = {
      title: `Delete the view ${view.name}?`,
      message: view.shared
        ? 'Nobody in the organization will see it any more. The products stay as they are.'
        : 'The products stay as they are.',
      action: 'Delete',
    };
    const dialog = this.dialog.open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
      data,
    });
    if (!(await firstValueFrom(dialog.afterClosed()))) {
      return;
    }
    const deleted = await this.viewState.run(() => this.views.delete(view.id));
    if (deleted) {
      await this.loadViews();
      this.show({ view: '', page: this.page() });
    }
  }

  protected emptyText(): string {
    if (this.search()) {
      return `No products match “${this.search()}”.`;
    }
    if (this.status() || this.category()) {
      return 'No products match these filters.';
    }
    return this.mayManage
      ? 'There are no products yet. Create the first one with New product.'
      : 'There are no products yet.';
  }

  private async openDialog(data: SaveViewData): Promise<SavedView | undefined> {
    const dialog = this.dialog.open<SaveViewDialog, SaveViewData, SavedView>(SaveViewDialog, {
      data,
    });
    return firstValueFrom(dialog.afterClosed());
  }

  private async loadViews(): Promise<void> {
    // The list still works without saved views, so a failure only shows next to the menu.
    await this.viewState.run(async () => this.savedViews.set(await this.views.list(PRODUCT_LIST)));
  }

  private async loadFields(): Promise<void> {
    try {
      this.fields.set(await this.customFields.published(PRODUCT_ENTITY));
    } catch {
      // The list still works without custom columns.
    }
  }

  private async loadCategories(): Promise<void> {
    try {
      this.categories.set((await this.api.options()).categories);
    } catch {
      // The list still works without the category filter.
    }
  }
}
