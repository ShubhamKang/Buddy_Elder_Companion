import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Addresses from './addressespage';
import { addressesApi } from '../api/profiles';
import { useAuth } from '../auth/AuthContext';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/profiles', () => ({ addressesApi: { list: jest.fn() } }));
jest.mock('./mapcomp', () => () => null);
jest.mock('./adressformpage', () => () => null);

const renderPage = () =>
  render(
    <MemoryRouter initialEntries={['/addresses']}>
      <Addresses />
    </MemoryRouter>
  );

beforeEach(() => {
  jest.resetAllMocks();
  jest.spyOn(console, 'log').mockImplementation(() => {});
  useAuth.mockReturnValue({ user: { id: 'e1', role: 'ELDER' } });
});

afterEach(() => jest.restoreAllMocks());

describe('Addresses page', () => {
  it('loads the saved addresses once and lists them', async () => {
    addressesApi.list.mockResolvedValue({
      content: [{ id: 'a1', label: 'Mother house', line1: '12 Lake Road', city: 'Pune', latitude: 18.5, longitude: 73.8, primary: true }],
    });
    renderPage();

    expect((await screen.findAllByText('Mother house')).length).toBeGreaterThan(0);
    expect(addressesApi.list).toHaveBeenCalledTimes(1);
  });

  it('shows no addresses when loading fails', async () => {
    jest.spyOn(console, 'error').mockImplementation(() => {});
    addressesApi.list.mockRejectedValue(new Error('network'));
    renderPage();

    await waitFor(() => expect(addressesApi.list).toHaveBeenCalledTimes(1));
    expect(screen.queryByText('Mother house')).not.toBeInTheDocument();
  });
});
