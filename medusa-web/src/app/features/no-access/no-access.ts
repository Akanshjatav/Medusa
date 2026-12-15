import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';

/** For unknown addresses, missing permission and deactivated modules alike. */
@Component({
  imports: [MatButtonModule, RouterLink],
  selector: 'app-no-access',
  template: `
    <h1>This page is not available</h1>
    <p>
      It may not exist, its module may be turned off, or your account may not have access to it.
    </p>
    <a matButton="outlined" routerLink="/">Go to the dashboard</a>
  `,
})
export class NoAccess {}
