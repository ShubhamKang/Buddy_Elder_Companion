import React from 'react';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import VerificationCard from './VerificationCard';
import { documentsApi } from '../api/documents';
import { resetBlobCache } from '../hooks/useAuthedBlob';

jest.mock('../api/documents', () => ({
  documentsApi: { view: jest.fn(), fetchBlob: jest.fn() },
  photoPath: (id) => `/buddies/${id}/photo`,
}));

const doc = (over) => ({ id: 'd1', type: 'SUPPORTING', label: null, contentType: 'application/pdf', sizeBytes: 204800, ...over });
const PHOTO = doc({ id: 'p1', type: 'PHOTO', contentType: 'image/jpeg', sizeBytes: 2048 });
const ID_PROOF = doc({ id: 'i1', type: 'ID_PROOF', label: 'Aadhaar card', contentType: 'image/png' });
const POLICE = doc({ id: 's1', label: 'Police verification' });

const buddy = (documents) => ({
  userId: 'b1',
  fullName: 'Ravi Kumar',
  skills: 'cooking, driving',
  yearsExperience: 3,
  verificationStatus: 'PENDING',
  documents,
});

// Rendering is wrapped in act so the avatar's photo request settles before the test continues.
const setup = async (documents, onDecide = jest.fn()) => {
  const user = userEvent.setup();
  await act(async () => {
    render(<VerificationCard v={buddy(documents)} onDecide={onDecide} />);
  });
  return { user, onDecide };
};

beforeEach(() => {
  jest.resetAllMocks();
  resetBlobCache();
  documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
});

describe('VerificationCard', () => {
  it('lists the evidence the buddy provided', async () => {
    await setup([PHOTO, ID_PROOF, POLICE]);

    expect(screen.getByText('Ravi Kumar')).toBeInTheDocument();
    expect(screen.getByText('Aadhaar card')).toBeInTheDocument();
    expect(screen.getByText('Police verification')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'View Aadhaar card' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'View Police verification' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Approve' })).toBeEnabled();
  });

  it('asks the server for the buddy photo', async () => {
    await setup([PHOTO, ID_PROOF]);

    await waitFor(() => expect(documentsApi.fetchBlob).toHaveBeenCalledWith('/buddies/b1/photo'));
  });

  it('cannot be approved without an ID proof, and says why', async () => {
    const { user, onDecide } = await setup([PHOTO]);

    const approve = screen.getByRole('button', { name: 'Approve' });
    expect(approve).toBeDisabled();
    expect(screen.getByText('Approval needs a profile photo and an ID proof.')).toBeInTheDocument();
    expect(screen.getByText('Missing')).toBeInTheDocument();
    await user.click(approve);
    expect(onDecide).not.toHaveBeenCalled();
  });

  it('cannot be approved without a photo', async () => {
    await setup([ID_PROOF]);

    expect(screen.getByRole('button', { name: 'Approve' })).toBeDisabled();
  });

  it('can always be rejected', async () => {
    const { user, onDecide } = await setup([]);

    await user.click(screen.getByRole('button', { name: 'Reject' }));

    expect(onDecide).toHaveBeenCalledWith(false);
  });

  it('reports an approval decision', async () => {
    const { user, onDecide } = await setup([PHOTO, ID_PROOF]);

    await user.click(screen.getByRole('button', { name: 'Approve' }));

    expect(onDecide).toHaveBeenCalledWith(true);
  });

  it('opens a document, and shows the problem if it cannot be opened', async () => {
    const { user } = await setup([PHOTO, ID_PROOF]);
    documentsApi.view.mockRejectedValueOnce({ response: { data: { message: 'File not found' } } });

    await user.click(screen.getByRole('button', { name: 'View Aadhaar card' }));

    expect(documentsApi.view).toHaveBeenCalledWith('i1');
    expect(await screen.findByRole('alert')).toHaveTextContent('File not found');
  });

  it('says when there are no supporting documents', async () => {
    await setup([PHOTO, ID_PROOF]);

    expect(screen.getByText('No supporting documents.')).toBeInTheDocument();
  });
});
