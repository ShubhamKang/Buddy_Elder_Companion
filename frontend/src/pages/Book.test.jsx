import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import Book from './Book';
import { bookingsApi } from '../api/endpoints';
import { addressesApi } from '../api/profiles';
import { useAuth } from '../auth/AuthContext';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/endpoints', () => ({ bookingsApi: { create: jest.fn() } }));
jest.mock('../api/profiles', () => ({ addressesApi: { list: jest.fn() } }));
jest.mock('../components/BottomNavBar', () => () => null);

const ADDRESS = { id: 'a1', label: 'Home', line1: '1 Main St', city: 'Pune', latitude: 18.5, longitude: 73.8, primary: true };

const renderBook = (url) =>
  render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/book" element={<Book />} />
        <Route path="/bookings/:id" element={<div>Booking page</div>} />
      </Routes>
    </MemoryRouter>
  );

const submit = async (user) => {
  await screen.findByText('1 Main St, Pune');
  await user.click(screen.getByRole('button', { name: /Request a buddy/ }));
};

beforeEach(() => {
  localStorage.clear();
  useAuth.mockReturnValue({ user: { id: 'e1', role: 'ELDER' } });
  addressesApi.list.mockResolvedValue({ content: [ADDRESS] });
  bookingsApi.create.mockResolvedValue({ id: 'new-booking' });
});

describe('Book screen with a chosen buddy', () => {
  it('sends the chosen buddy id and keeps the notes as typed', async () => {
    const user = userEvent.setup();
    renderBook('/book?buddy=b1&name=Ravi');

    await user.type(await screen.findByLabelText('What do you need help with?'), 'Collect my medicines');
    await submit(user);

    await waitFor(() => expect(bookingsApi.create).toHaveBeenCalledTimes(1));
    const body = bookingsApi.create.mock.calls[0][0];
    expect(body.requestedBuddyId).toBe('b1');
    expect(body.serviceNotes).toBe('Collect my medicines');
    expect(await screen.findByText('Booking page')).toBeInTheDocument();
  });

  it('says who the request is going to', async () => {
    renderBook('/book?buddy=b1&name=Ravi');
    expect(await screen.findByText(/Sending this request to/)).toHaveTextContent('Sending this request to Ravi');
  });

  it('lets the elder ask any nearby buddy instead', async () => {
    const user = userEvent.setup();
    renderBook('/book?buddy=b1&name=Ravi');

    await user.click(await screen.findByRole('button', { name: 'Ask any nearby buddy instead' }));
    expect(screen.queryByText(/Sending this request to/)).not.toBeInTheDocument();
    await submit(user);

    await waitFor(() => expect(bookingsApi.create).toHaveBeenCalledTimes(1));
    expect(bookingsApi.create.mock.calls[0][0]).not.toHaveProperty('requestedBuddyId');
  });

  it('shows the server message when the buddy is not available', async () => {
    bookingsApi.create.mockRejectedValue({ response: { status: 409, data: { message: 'That buddy is not available right now' } } });
    const user = userEvent.setup();
    renderBook('/book?buddy=b1&name=Ravi');

    await submit(user);

    expect(await screen.findByRole('alert')).toHaveTextContent('That buddy is not available right now');
    expect(screen.queryByText('Booking page')).not.toBeInTheDocument();
  });
});

describe('Book screen without a chosen buddy', () => {
  it('sends an open request', async () => {
    const user = userEvent.setup();
    renderBook('/book');

    await submit(user);

    await waitFor(() => expect(bookingsApi.create).toHaveBeenCalledTimes(1));
    expect(bookingsApi.create.mock.calls[0][0]).not.toHaveProperty('requestedBuddyId');
    expect(screen.queryByText(/Sending this request to/)).not.toBeInTheDocument();
  });
});
