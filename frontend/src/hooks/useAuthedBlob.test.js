import { act, renderHook, waitFor } from '@testing-library/react';
import { invalidateBlob, resetBlobCache, useAuthedBlob } from './useAuthedBlob';
import { documentsApi } from '../api/documents';

jest.mock('../api/documents', () => ({ documentsApi: { fetchBlob: jest.fn() } }));

let counter;
beforeEach(() => {
  jest.resetAllMocks();
  resetBlobCache();
  counter = 0;
  global.URL.createObjectURL = jest.fn(() => `blob:file-${++counter}`);
  global.URL.revokeObjectURL = jest.fn();
});

describe('useAuthedBlob', () => {
  it('fetches the file with the session and returns an object URL', async () => {
    documentsApi.fetchBlob.mockResolvedValue(new Blob(['x']));
    const { result } = renderHook(() => useAuthedBlob('/buddies/b1/photo'));

    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.url).toBe('blob:file-1'));
    expect(result.current.loading).toBe(false);
    expect(documentsApi.fetchBlob).toHaveBeenCalledWith('/buddies/b1/photo');
  });

  it('returns no URL, and no error, when the file does not exist', async () => {
    documentsApi.fetchBlob.mockRejectedValue({ response: { status: 404 } });
    const { result } = renderHook(() => useAuthedBlob('/buddies/b2/photo'));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.url).toBeNull();
  });

  it('does nothing without a path', () => {
    const { result } = renderHook(() => useAuthedBlob(null));

    expect(result.current).toEqual({ url: null, loading: false });
    expect(documentsApi.fetchBlob).not.toHaveBeenCalled();
  });

  it('fetches the same file once however many components ask for it', async () => {
    documentsApi.fetchBlob.mockResolvedValue(new Blob(['x']));
    const first = renderHook(() => useAuthedBlob('/buddies/b3/photo'));
    const second = renderHook(() => useAuthedBlob('/buddies/b3/photo'));

    await waitFor(() => expect(first.result.current.url).not.toBeNull());
    await waitFor(() => expect(second.result.current.url).toBe(first.result.current.url));
    expect(documentsApi.fetchBlob).toHaveBeenCalledTimes(1);
  });

  it('tries again later after a network failure instead of remembering it', async () => {
    documentsApi.fetchBlob.mockRejectedValueOnce(new Error('offline'));
    const first = renderHook(() => useAuthedBlob('/buddies/b4/photo'));
    await waitFor(() => expect(first.result.current.loading).toBe(false));
    expect(first.result.current.url).toBeNull();

    documentsApi.fetchBlob.mockResolvedValue(new Blob(['x']));
    const second = renderHook(() => useAuthedBlob('/buddies/b4/photo'));
    await waitFor(() => expect(second.result.current.url).not.toBeNull());
  });

  it('shows the new file after it is replaced', async () => {
    documentsApi.fetchBlob.mockResolvedValue(new Blob(['old']));
    const { result } = renderHook(() => useAuthedBlob('/buddies/b5/photo'));
    await waitFor(() => expect(result.current.url).toBe('blob:file-1'));

    documentsApi.fetchBlob.mockResolvedValue(new Blob(['new']));
    await act(async () => {
      invalidateBlob('/buddies/b5/photo');
    });

    await waitFor(() => expect(result.current.url).toBe('blob:file-2'));
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:file-1');
  });
});
