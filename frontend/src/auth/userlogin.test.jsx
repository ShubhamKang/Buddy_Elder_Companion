import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import UserLogin from './userlogin';
import { useAuth } from './AuthContext';

jest.mock('./AuthContext', () => ({ useAuth: jest.fn() }));

const renderLogin = () =>
  render(
    <MemoryRouter initialEntries={['/']}>
      <Routes>
        <Route path="/" element={<UserLogin />} />
        <Route path="/home" element={<div>Elder home</div>} />
        <Route path="/userinfo" element={<div>Profile setup</div>} />
        <Route path="/buddy-login" element={<div>Buddy login page</div>} />
      </Routes>
    </MemoryRouter>
  );

let login;
let register;

beforeEach(() => {
  login = jest.fn().mockResolvedValue({ role: 'ELDER' });
  register = jest.fn().mockResolvedValue({ role: 'ELDER' });
  useAuth.mockReturnValue({ login, register });
});

describe('UserLogin', () => {
  it('signs in with the entered credentials and opens the home screen', async () => {
    const user = userEvent.setup();
    renderLogin();

    await user.type(screen.getByLabelText('Email'), 'asha@example.com');
    await user.type(screen.getByLabelText('Password'), 'Secret@123');
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    await waitFor(() => expect(screen.getByText('Elder home')).toBeInTheDocument());
    expect(login).toHaveBeenCalledWith({ email: 'asha@example.com', password: 'Secret@123' });
  });

  it('shows a clear message when the credentials are rejected', async () => {
    login.mockRejectedValue({ response: { status: 401, data: {} } });
    const user = userEvent.setup();
    renderLogin();

    await user.type(screen.getByLabelText('Email'), 'asha@example.com');
    await user.type(screen.getByLabelText('Password'), 'wrong-password');
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByText('Invalid email or password.')).toBeInTheDocument();
    expect(screen.queryByText('Elder home')).not.toBeInTheDocument();
  });

  it('registers an elder and continues to profile setup', async () => {
    const user = userEvent.setup();
    renderLogin();

    await user.click(screen.getByRole('button', { name: 'Create an account' }));
    await user.type(screen.getByLabelText('Full Name'), 'Asha Rao');
    await user.type(screen.getByLabelText('Email'), 'asha@example.com');
    await user.type(screen.getByLabelText('Password'), 'Secret@123');
    await user.click(screen.getByRole('button', { name: 'Create Account' }));

    await waitFor(() => expect(screen.getByText('Profile setup')).toBeInTheDocument());
    expect(register).toHaveBeenCalledWith(
      expect.objectContaining({ email: 'asha@example.com', fullName: 'Asha Rao', role: 'ELDER' })
    );
  });

  it('links to the buddy login', async () => {
    const user = userEvent.setup();
    renderLogin();
    await user.click(screen.getByRole('button', { name: /Login as a Buddy/ }));
    expect(screen.getByText('Buddy login page')).toBeInTheDocument();
  });
});
