import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import Avatar from './Avatar';
import { resetBlobCache } from '../../hooks/useAuthedBlob';
import { documentsApi } from '../../api/documents';

jest.mock('../../api/documents', () => ({
  documentsApi: { fetchBlob: jest.fn() },
  photoPath: (id) => `/buddies/${id}/photo`,
}));

beforeEach(() => {
  jest.resetAllMocks();
  resetBlobCache();
  global.URL.createObjectURL = jest.fn(() => 'blob:photo');
  global.URL.revokeObjectURL = jest.fn();
});

describe('Avatar', () => {
  it('shows initials when no photo is asked for', () => {
    const { container } = render(<Avatar name="Ravi Kumar" />);

    expect(screen.getByText('RK')).toBeInTheDocument();
    expect(container.querySelector('img')).toBeNull();
    expect(documentsApi.fetchBlob).not.toHaveBeenCalled();
  });

  it('shows the buddy photo once it has loaded', async () => {
    documentsApi.fetchBlob.mockResolvedValue(new Blob(['x']));
    const { container } = render(<Avatar name="Ravi Kumar" photoOf="b1" />);

    await waitFor(() => expect(container.querySelector('img')).not.toBeNull());
    expect(container.querySelector('img')).toHaveAttribute('src', 'blob:photo');
    expect(documentsApi.fetchBlob).toHaveBeenCalledWith('/buddies/b1/photo');
    expect(screen.queryByText('RK')).not.toBeInTheDocument();
  });

  it('keeps the initials while the photo loads and when the buddy has none', async () => {
    documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
    const { container } = render(<Avatar name="Ravi Kumar" photoOf="b2" />);

    expect(screen.getByText('RK')).toBeInTheDocument();
    await waitFor(() => expect(documentsApi.fetchBlob).toHaveBeenCalled());
    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByText('RK')).toBeInTheDocument();
  });
});
