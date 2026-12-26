import React from 'react';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import BuddyDocuments from './BuddyDocuments';
import { documentsApi } from '../api/documents';
import { profilesApi } from '../api/profiles';
import { useAuth } from '../auth/AuthContext';

jest.mock('../auth/AuthContext', () => ({ useAuth: jest.fn() }));
jest.mock('../api/documents', () => ({
  documentsApi: { list: jest.fn(), upload: jest.fn(), remove: jest.fn(), view: jest.fn(), fetchBlob: jest.fn() },
  photoPath: (id) => `/buddies/${id}/photo`,
}));
jest.mock('../api/profiles', () => ({ profilesApi: { getMyBuddyProfile: jest.fn() } }));
jest.mock('../components/BottomNavBar', () => () => null);

const doc = (over) => ({
  id: 'd1',
  type: 'SUPPORTING',
  label: null,
  contentType: 'application/pdf',
  sizeBytes: 204800,
  createdAt: '2026-12-20T10:00:00Z',
  ...over,
});

const PHOTO = doc({ id: 'p1', type: 'PHOTO', contentType: 'image/jpeg', sizeBytes: 2048 });
const POLICE = doc({ id: 'd2', label: 'Police verification' });

const fileOf = (name, type, size = 100) => {
  const file = new File(['x'], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
};

const setup = ({ documents = [], status = 'PENDING', note = null, profile } = {}) => {
  useAuth.mockReturnValue({ user: { id: 'b1', role: 'BUDDY' } });
  documentsApi.list.mockResolvedValue(documents);
  documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
  if (profile === null) {
    profilesApi.getMyBuddyProfile.mockRejectedValue({ response: { status: 404 } });
  } else {
    profilesApi.getMyBuddyProfile.mockResolvedValue({ verificationStatus: status, verificationNote: note });
  }
  const user = userEvent.setup({ applyAccept: false });
  render(
    <MemoryRouter>
      <BuddyDocuments />
    </MemoryRouter>
  );
  return user;
};

beforeEach(() => {
  jest.resetAllMocks();
  global.URL.createObjectURL = jest.fn(() => 'blob:x');
});

describe('Buddy documents page', () => {
  it('shows what has been uploaded and what is still missing', async () => {
    setup({ documents: [PHOTO, POLICE] });

    expect(await screen.findByText('Police verification')).toBeInTheDocument();
    const photo = screen.getByRole('region', { name: 'Profile photo' });
    expect(within(photo).getByText('Uploaded')).toBeInTheDocument();
    const idProof = screen.getByRole('region', { name: 'ID proof' });
    expect(within(idProof).getByText('Not uploaded yet')).toBeInTheDocument();
    expect(screen.getByText('Your documents are waiting for review.')).toBeInTheDocument();
  });

  it('explains a rejection, shows the admin note and asks for new documents', async () => {
    setup({ documents: [PHOTO], status: 'REJECTED', note: 'ID photo is blurry' });

    expect(await screen.findByText(/Your documents were not approved/)).toBeInTheDocument();
    expect(screen.getByText(/ID photo is blurry/)).toBeInTheDocument();
    expect(screen.getByText(/Upload new documents to ask for another review/)).toBeInTheDocument();
  });

  it('says so when the buddy has not created a profile yet', async () => {
    setup({ documents: [], profile: null });

    expect(await screen.findByText(/Complete your profile so an admin can review your documents/)).toBeInTheDocument();
  });

  it('uploads an ID proof with the label that was typed', async () => {
    const user = setup({});
    documentsApi.upload.mockResolvedValue(doc({ id: 'i1', type: 'ID_PROOF', label: 'Aadhaar card' }));
    const file = fileOf('aadhaar.pdf', 'application/pdf');

    await user.type(await screen.findByLabelText('ID proof label'), 'Aadhaar card');
    await user.upload(screen.getByLabelText('ID proof file'), file);

    await waitFor(() => expect(documentsApi.upload).toHaveBeenCalledWith({ type: 'ID_PROOF', label: 'Aadhaar card', file }));
    await waitFor(() => expect(documentsApi.list).toHaveBeenCalledTimes(2));
  });

  it('uploads a profile photo', async () => {
    const user = setup({});
    documentsApi.upload.mockResolvedValue(PHOTO);
    const file = fileOf('me.jpg', 'image/jpeg');

    await user.upload(await screen.findByLabelText('Photo file'), file);

    await waitFor(() => expect(documentsApi.upload).toHaveBeenCalledWith({ type: 'PHOTO', label: undefined, file }));
  });

  it('refuses a file over 5 MB without sending it', async () => {
    const user = setup({});

    await user.upload(await screen.findByLabelText('Photo file'), fileOf('big.jpg', 'image/jpeg', 5 * 1024 * 1024 + 1));

    expect(await screen.findByRole('alert')).toHaveTextContent('Files can be at most 5 MB');
    expect(documentsApi.upload).not.toHaveBeenCalled();
  });

  it('refuses a file type that is not JPEG, PNG or PDF', async () => {
    const user = setup({});

    await user.upload(await screen.findByLabelText('Supporting document file'), fileOf('notes.txt', 'text/plain'));

    expect(await screen.findByRole('alert')).toHaveTextContent('Only JPEG, PNG or PDF files are accepted');
    expect(documentsApi.upload).not.toHaveBeenCalled();
  });

  it('shows the reason when the server refuses a file', async () => {
    const user = setup({});
    documentsApi.upload.mockRejectedValue({ response: { status: 400, data: { message: 'A profile photo must be a JPEG or PNG image' } } });

    await user.upload(await screen.findByLabelText('Photo file'), fileOf('me.png', 'image/png'));

    expect(await screen.findByRole('alert')).toHaveTextContent('A profile photo must be a JPEG or PNG image');
  });

  it('opens a document with the View button', async () => {
    const user = setup({ documents: [POLICE] });

    await user.click(await screen.findByRole('button', { name: 'View Police verification' }));

    expect(documentsApi.view).toHaveBeenCalledWith('d2');
  });

  it('deletes a supporting document after confirming', async () => {
    const user = setup({ documents: [POLICE] });
    documentsApi.remove.mockResolvedValue({});

    await user.click(await screen.findByRole('button', { name: 'Delete Police verification' }));
    expect(documentsApi.remove).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Delete document' }));

    await waitFor(() => expect(documentsApi.remove).toHaveBeenCalledWith('d2'));
    await waitFor(() => expect(documentsApi.list).toHaveBeenCalledTimes(2));
  });

  it('stops offering uploads at five supporting documents', async () => {
    const five = [1, 2, 3, 4, 5].map((n) => doc({ id: `s${n}`, label: `Certificate ${n}` }));
    setup({ documents: five });

    expect(await screen.findByText('You have reached the limit of 5 supporting documents.')).toBeInTheDocument();
    expect(screen.getByLabelText('Supporting document file')).toBeDisabled();
  });
});
