import React from 'react';
import { render, screen } from '@testing-library/react';
import App from './App';
import { AuthProvider } from './auth/AuthContext';
import { ToastProvider } from './components/ui/Toast';

// Smoke tests: the whole app tree mounts with the real providers and routing.
// No network is involved because no token is stored, so the auth context
// resolves to "signed out" without calling the API.

const renderApp = (path) => {
  window.history.pushState({}, '', path);
  return render(
    <AuthProvider>
      <ToastProvider>
        <App />
      </ToastProvider>
    </AuthProvider>
  );
};

beforeEach(() => localStorage.clear());

describe('App', () => {
  it('shows the elder sign-in screen to a signed-out visitor', async () => {
    renderApp('/');
    expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument();
  });

  it('shows the buddy sign-in screen at /buddy-login', async () => {
    renderApp('/buddy-login');
    expect(await screen.findByText('Buddy Partner')).toBeInTheDocument();
  });

  it('redirects a protected page to sign-in when signed out', async () => {
    renderApp('/bookings');
    expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument();
  });

  it('redirects the buddy documents page to sign-in when signed out', async () => {
    renderApp('/buddy/documents');
    expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument();
  });

  it('redirects unknown paths to sign-in', async () => {
    renderApp('/no-such-page');
    expect(await screen.findByRole('button', { name: 'Sign In' })).toBeInTheDocument();
  });
});
