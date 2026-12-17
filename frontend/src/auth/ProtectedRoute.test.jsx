import React from 'react';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import ProtectedRoute, { GuestOnly } from './ProtectedRoute';
import { useAuth } from './AuthContext';

jest.mock('./AuthContext', () => ({ useAuth: jest.fn() }));

const renderAt = (path, ui) =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/" element={<div>Login page</div>} />
        <Route path="/home" element={<div>Elder home</div>} />
        <Route path="/buddy-dashboard" element={<div>Buddy dashboard</div>} />
        <Route path="/secret" element={ui} />
      </Routes>
    </MemoryRouter>
  );

describe('ProtectedRoute', () => {
  it('shows a loader while the session is being restored', () => {
    useAuth.mockReturnValue({ user: null, loading: true });
    renderAt('/secret', <ProtectedRoute><div>Secret</div></ProtectedRoute>);
    expect(screen.getByText('Loading…')).toBeInTheDocument();
    expect(screen.queryByText('Secret')).not.toBeInTheDocument();
  });

  it('sends signed-out visitors to the login page', () => {
    useAuth.mockReturnValue({ user: null, loading: false });
    renderAt('/secret', <ProtectedRoute><div>Secret</div></ProtectedRoute>);
    expect(screen.getByText('Login page')).toBeInTheDocument();
  });

  it('renders the page for an allowed role', () => {
    useAuth.mockReturnValue({ user: { role: 'ELDER' }, loading: false });
    renderAt('/secret', <ProtectedRoute roles={['ELDER']}><div>Secret</div></ProtectedRoute>);
    expect(screen.getByText('Secret')).toBeInTheDocument();
  });

  it('sends a user with the wrong role to their own home', () => {
    useAuth.mockReturnValue({ user: { role: 'BUDDY' }, loading: false });
    renderAt('/secret', <ProtectedRoute roles={['ELDER']}><div>Secret</div></ProtectedRoute>);
    expect(screen.getByText('Buddy dashboard')).toBeInTheDocument();
    expect(screen.queryByText('Secret')).not.toBeInTheDocument();
  });

  it('lets any signed-in user through when no roles are required', () => {
    useAuth.mockReturnValue({ user: { role: 'BUDDY' }, loading: false });
    renderAt('/secret', <ProtectedRoute><div>Secret</div></ProtectedRoute>);
    expect(screen.getByText('Secret')).toBeInTheDocument();
  });
});

describe('GuestOnly', () => {
  it('shows the login page to signed-out visitors', () => {
    useAuth.mockReturnValue({ user: null, loading: false });
    renderAt('/secret', <GuestOnly><div>Guest content</div></GuestOnly>);
    expect(screen.getByText('Guest content')).toBeInTheDocument();
  });

  it('skips signed-in users to their home', () => {
    useAuth.mockReturnValue({ user: { role: 'ELDER' }, loading: false });
    renderAt('/secret', <GuestOnly><div>Guest content</div></GuestOnly>);
    expect(screen.getByText('Elder home')).toBeInTheDocument();
  });
});
