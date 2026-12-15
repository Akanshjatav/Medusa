import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, Router } from '@angular/router';
import { safeReturnUrl } from '../../core/auth/auth.guard';

/** Shown when the user cannot be loaded, for example because the backend is down. */
@Component({
  imports: [MatButtonModule],
  selector: 'app-unavailable',
  styles: `
    main {
      max-width: 32rem;
      margin: 20vh auto 0;
      padding: 1rem;
      text-align: center;
    }
  `,
  template: `
    <main>
      <h1>MEDUSA is not available</h1>
      <p>The server cannot be reached. You are still logged in.</p>
      <button matButton="filled" type="button" (click)="retry()">Try again</button>
    </main>
  `,
})
export class Unavailable {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected retry(): void {
    void this.router.navigateByUrl(
      safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl')),
    );
  }
}
