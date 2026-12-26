import React from 'react';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import Bookings from './Bookings';
import { bookingsApi } from '../api/endpoints';
import { useAuth } from '../auth/AuthContext';
import { documentsApi } from '../api/documents';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/endpoints', () => ({
  bookingsApi: { mineElder: jest.fn(), mineBuddy: jest.fn(), open: jest.fn(), accept: jest.fn(), reject: jest.fn() },
}));
jest.mock('../components/BottomNavBar', () => () => null);
// Buddy photos are fetched over the network; these tests are about the booking screens.
jest.mock('../api/documents', () => ({
  documentsApi: { fetchBlob: jest.fn() },
  photoPath: (id) => `/buddies/${id}/photo`,
}));

const booking = (over) => ({
  id: 'bk-1',
  elderName: 'Asha Elder',
  buddyId: null,
  buddyName: null,
  status: 'REQUESTED',
  type: 'INSTANT',
  serviceNotes: 'Collect my medicines',
  city: 'Pune',
  createdAt: '2026-12-17T10:00:00Z',
  requestedBuddyId: null,
  requestedBuddyName: null,
  ...over,
});

const renderList = (url) =>
  render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/bookings" element={<Bookings />} />
      </Routes>
    </MemoryRouter>
  );

const page = (content) => ({ content, last: true });

beforeEach(() => {
  jest.resetAllMocks();
  documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
});

describe('Bookings list for an elder', () => {
  beforeEach(() => useAuth.mockReturnValue({ user: { id: 'e1', role: 'ELDER' } }));

  it('shows which buddy a request is waiting on', async () => {
    bookingsApi.mineElder.mockResolvedValue(
      page([booking({ requestedBuddyId: 'b1', requestedBuddyName: 'Ravi Buddy' })])
    );
    renderList('/bookings');

    expect(await screen.findByText('Waiting for Ravi Buddy')).toBeInTheDocument();
    expect(screen.queryByText(/Finding a buddy/)).not.toBeInTheDocument();
  });

  it('keeps the existing wording for an open request', async () => {
    bookingsApi.mineElder.mockResolvedValue(page([booking({})]));
    renderList('/bookings');

    expect(await screen.findByText(/Finding a buddy/)).toBeInTheDocument();
  });
});

describe('Bookings list for a buddy', () => {
  beforeEach(() => useAuth.mockReturnValue({ user: { id: 'b1', role: 'BUDDY' } }));

  it('marks requests addressed to them and not open ones', async () => {
    bookingsApi.open.mockResolvedValue(
      page([
        booking({ id: 'bk-1', requestedBuddyId: 'b1', requestedBuddyName: 'Ravi Buddy' }),
        booking({ id: 'bk-2', serviceNotes: 'Walk in the park' }),
      ])
    );
    renderList('/bookings?tab=open');

    expect(await screen.findByText('Requested you')).toBeInTheDocument();
    expect(screen.getAllByText('Requested you')).toHaveLength(1);
    expect(screen.getByText('Walk in the park')).toBeInTheDocument();
  });
});
