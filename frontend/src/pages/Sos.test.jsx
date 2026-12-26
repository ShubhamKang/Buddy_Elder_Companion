import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Sos from './Sos';
import { sosApi } from '../api/endpoints';
import { useAuth } from '../auth/AuthContext';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/endpoints', () => ({
  sosApi: { listContacts: jest.fn(), listAlerts: jest.fn(), addContact: jest.fn(), removeContact: jest.fn(), trigger: jest.fn(), resolve: jest.fn() },
}));
jest.mock('../components/BottomNavBar', () => () => null);

const MEERA = { id: 'c1', name: 'Meera', phone: '+911111111111', relationship: 'Family', email: 'meera@example.com' };
const NEIGHBOUR = { id: 'c2', name: 'Raj', phone: '+912222222222', relationship: 'Neighbour', email: null };

const setup = (contacts = []) => {
  useAuth.mockReturnValue({ user: { id: 'e1', role: 'ELDER', fullName: 'Asha Rao' } });
  sosApi.listContacts.mockResolvedValue(contacts);
  sosApi.listAlerts.mockResolvedValue({ content: [] });
  sosApi.addContact.mockResolvedValue({});
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <Sos />
    </MemoryRouter>
  );
  return user;
};

const fillContact = async (user, { name = 'Meera', phone = '+911111111111', email } = {}) => {
  await user.type(await screen.findByLabelText('Name'), name);
  await user.type(screen.getByLabelText('Phone'), phone);
  if (email !== undefined) await user.type(screen.getByLabelText('Email (optional)'), email);
  await user.click(screen.getByRole('button', { name: /Save contact/ }));
};

beforeEach(() => jest.resetAllMocks());

describe('SOS emergency contacts', () => {
  it('saves a contact with an email address', async () => {
    const user = setup();

    await fillContact(user, { email: ' meera@example.com ' });

    await waitFor(() => expect(sosApi.addContact).toHaveBeenCalledWith({
      name: 'Meera', phone: '+911111111111', relationship: 'Family', email: 'meera@example.com',
    }));
  });

  it('saves a contact without an email address', async () => {
    const user = setup();

    await fillContact(user);

    await waitFor(() => expect(sosApi.addContact).toHaveBeenCalledTimes(1));
    expect(sosApi.addContact.mock.calls[0][0]).not.toHaveProperty('email');
  });

  it('refuses an email address that is not valid', async () => {
    const user = setup();

    await fillContact(user, { email: 'meera at example' });

    expect(await screen.findByRole('alert')).toHaveTextContent('Please enter a valid email address, or leave it empty.');
    expect(sosApi.addContact).not.toHaveBeenCalled();
  });

  it('shows each contact email and says who is alerted by email', async () => {
    setup([MEERA, NEIGHBOUR]);

    expect(await screen.findByText('meera@example.com')).toBeInTheDocument();
    expect(screen.getByText('Contacts with an email address are also emailed your location when you send an SOS.')).toBeInTheDocument();
  });
});
