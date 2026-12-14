import { ApplicationConfig, inject, provideAppInitializer, provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { AuthConfig, OAuthService, provideOAuthClient } from 'angular-oauth2-oidc';
import { routes } from './app.routes';

/** Authorization code flow with PKCE against Keycloak. The SPA is a public client. */
export const authConfig: AuthConfig = {
  issuer: 'http://localhost:18180/realms/invoices',
  clientId: 'invoice-web',
  responseType: 'code',
  scope: 'openid profile email',
  redirectUri: window.location.origin + '/',
  requireHttps: false,
  showDebugInformation: false
};

export const appConfig: ApplicationConfig = {
  providers: [
    provideZonelessChangeDetection(),
    provideRouter(routes),
    provideHttpClient(withInterceptorsFromDi()),
    // Adds "Authorization: Bearer <access token>" to every call to /api.
    provideOAuthClient({ resourceServer: { allowedUrls: ['/api'], sendAccessToken: true } }),
    provideAppInitializer(async () => {
      const oauth = inject(OAuthService);
      oauth.configure(authConfig);
      oauth.setupAutomaticSilentRefresh();
      await oauth.loadDiscoveryDocumentAndLogin();
    })
  ]
};
