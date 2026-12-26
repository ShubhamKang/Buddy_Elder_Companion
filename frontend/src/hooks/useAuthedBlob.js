import { useEffect, useState } from 'react';
import { documentsApi } from '../api/documents';

// path -> Promise of an object URL, or null when the file does not exist. Shared by every
// component so a list of buddies fetches each photo once.
const cache = new Map();
const INVALIDATED = 'authed-blob:invalidated';

function load(path) {
  if (!cache.has(path)) {
    cache.set(
      path,
      documentsApi
        .fetchBlob(path)
        .then((blob) => URL.createObjectURL(blob))
        .catch((err) => {
          // A missing file is a fact worth remembering; a failed request is not.
          if (err?.response?.status !== 404) cache.delete(path);
          return null;
        })
    );
  }
  return cache.get(path);
}

/** Forgets a file so the next view fetches it again, for example after a photo is replaced. */
export function invalidateBlob(path) {
  const cached = cache.get(path);
  cache.delete(path);
  if (cached) cached.then((url) => url && URL.revokeObjectURL(url));
  window.dispatchEvent(new CustomEvent(INVALIDATED, { detail: path }));
}

export function resetBlobCache() {
  cache.clear();
}

/**
 * Loads a protected file (such as a buddy photo) using the signed-in session and returns an
 * object URL to show it with. `url` stays null while loading and when there is no file.
 */
export function useAuthedBlob(path) {
  const [state, setState] = useState({ url: null, loading: Boolean(path) });
  const [version, setVersion] = useState(0);

  useEffect(() => {
    const onInvalidated = (e) => {
      if (e.detail === path) setVersion((v) => v + 1);
    };
    window.addEventListener(INVALIDATED, onInvalidated);
    return () => window.removeEventListener(INVALIDATED, onInvalidated);
  }, [path]);

  useEffect(() => {
    if (!path) {
      setState({ url: null, loading: false });
      return undefined;
    }
    let active = true;
    setState((s) => ({ ...s, loading: true }));
    load(path).then((url) => {
      if (active) setState({ url, loading: false });
    });
    return () => {
      active = false;
    };
  }, [path, version]);

  return state;
}
