import { Component, inject } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { OAuthService } from 'angular-oauth2-oidc';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink],
  template: `
    <header>
      <a routerLink="/" class="brand" style="color:#fff;text-decoration:none">INVOICE<span>APP</span></a>
      <span class="spacer"></span>
      <span>{{ user() }} · {{ org() }}</span>
      <button (click)="logout()">Log out</button>
    </header>
    <main><router-outlet /></main>
  `
})
export class AppComponent {
  private oauth = inject(OAuthService);

  user(): string { return (this.oauth.getIdentityClaims() as Record<string, string>)?.['preferred_username'] ?? ''; }
  org(): string { return (this.oauth.getIdentityClaims() as Record<string, string>)?.['org'] ?? ''; }
  logout(): void { this.oauth.logOut(); }
}
