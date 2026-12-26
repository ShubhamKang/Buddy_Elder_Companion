import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import BookingDetail from './BookingDetail';
import { bookingsApi, paymentsApi } from '../api/endpoints';
import { profilesApi } from '../api/profiles';
import { useAuth } from '../auth/AuthContext';
import { documentsApi } from '../api/documents';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/endpoints', () => ({
  bookingsApi: { get: jest.fn(), openToAll: jest.fn(), accept: jest.fn(), reject: jest.fn(), cancel: jest.fn() },
  paymentsApi: { get: jest.fn() },
  reviewsApi: { get: jest.fn() },
}));
jest.mock('../api/profiles', () => ({ profilesApi: { getBuddy: jest.fn() } }));
jest.mock('../components/BottomNavBar', () => () => null);
// Buddy photos are fetched over the network; these tests are about the booking screens.
jest.mock('../api/documents', () => ({
  documentsApi: { fetchBlob: jest.fn() },
  photoPath: (id) => `/buddies/${id}/photo`,
}));
jest.mock('../components/LiveTracking', () => () => null);

const base = {
  id: 'bk-1',
  elderId: 'e1',
  elderName: 'Asha Elder',
  buddyId: null,
  buddyName: null,
  type: 'INSTANT',
  serviceNotes: 'Collect my medicines',
  addressLine: '1 Main St',
  city: 'Pune',
  createdAt: '2026-12-17T10:00:00Z',
  requestedBuddyId: null,
  requestedBuddyName: null,
};
const directed = { ...base, requestedBuddyId: 'b1', requestedBuddyName: 'Ravi Buddy' };

const renderDetail = () =>
  render(
    <MemoryRouter initialEntries={['/bookings/bk-1']}>
      <Routes>
        <Route path="/bookings/:id" element={<BookingDetail />} />
      </Routes>
    </MemoryRouter>
  );

const asElder = () => useAuth.mockReturnValue({ user: { id: 'e1', role: 'ELDER' } });
const asBuddy = (id) => useAuth.mockReturnValue({ user: { id, role: 'BUDDY' } });

beforeEach(() => {
  jest.resetAllMocks();
  documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
});

describe('BookingDetail for an elder with a request for one buddy', () => {
  beforeEach(asElder);

  it('says who the elder is waiting for and offers to ask other buddies', async () => {
    bookingsApi.get.mockResolvedValue({ ...directed, status: 'REQUESTED' });
    renderDetail();

    expect(await screen.findByText(/Waiting for Ravi Buddy to respond/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ask other buddies instead' })).toBeInTheDocument();
    expect(screen.queryByText(/Finding a buddy/)).not.toBeInTheDocument();
  });

  it('says the buddy declined and opens the request to everyone', async () => {
    const user = userEvent.setup();
    bookingsApi.get.mockImplementation((id) =>
      Promise.resolve(id === 'bk-1' ? { ...directed, status: 'REJECTED' } : { ...base, id: 'bk-2', status: 'REQUESTED', reopenedFromId: 'bk-1' })
    );
    bookingsApi.openToAll.mockResolvedValue({ ...base, id: 'bk-2', status: 'REQUESTED' });
    renderDetail();

    expect(await screen.findByText('Ravi Buddy declined this request.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Ask other buddies' }));

    await waitFor(() => expect(bookingsApi.openToAll).toHaveBeenCalledWith('bk-1'));
    await waitFor(() => expect(bookingsApi.get).toHaveBeenCalledWith('bk-2'));
    expect(await screen.findByText(/Finding a buddy/)).toBeInTheDocument();
  });

  it('keeps the existing wording for a request that was not for one buddy', async () => {
    bookingsApi.get.mockResolvedValue({ ...base, status: 'REQUESTED' });
    renderDetail();

    expect(await screen.findByText(/Finding a buddy/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Ask other buddies/ })).not.toBeInTheDocument();
  });

  it('keeps the existing wording for a declined open request', async () => {
    bookingsApi.get.mockResolvedValue({ ...base, status: 'REJECTED' });
    renderDetail();

    expect(await screen.findByText('This request was declined.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Ask other buddies/ })).not.toBeInTheDocument();
  });

  it('does not offer to ask others once the buddy accepted', async () => {
    paymentsApi.get.mockRejectedValue({ response: { status: 404 } });
    profilesApi.getBuddy.mockResolvedValue({});
    bookingsApi.get.mockResolvedValue({ ...directed, status: 'ACCEPTED', buddyId: 'b1', buddyName: 'Ravi Buddy' });
    renderDetail();

    await screen.findAllByText('Ravi Buddy');
    expect(screen.queryByRole('button', { name: /Ask other buddies/ })).not.toBeInTheDocument();
  });
});

describe('BookingDetail for the requested buddy', () => {
  it('says the request is for them and shows accept and decline', async () => {
    asBuddy('b1');
    bookingsApi.get.mockResolvedValue({ ...directed, status: 'REQUESTED' });
    renderDetail();

    expect(await screen.findByText('Asha Elder asked for you.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Accept' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Decline' })).toBeInTheDocument();
  });
});
