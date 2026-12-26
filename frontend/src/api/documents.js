import api from './client';

export const photoPath = (userId) => `/buddies/${userId}/photo`;
export const contentPath = (documentId) => `/documents/${documentId}/content`;

export const documentsApi = {
  list: () => api.get('/buddies/me/documents').then((r) => r.data),

  /** Uploads a photo, ID proof or supporting document. `type` is PHOTO, ID_PROOF or SUPPORTING. */
  upload: ({ type, label, file }) => {
    const form = new FormData();
    form.append('type', type);
    if (label) form.append('label', label);
    form.append('file', file);
    // The client defaults to JSON, which axios would use to turn the form into JSON.
    return api
      .post('/buddies/me/documents', form, { headers: { 'Content-Type': 'multipart/form-data' } })
      .then((r) => r.data);
  },

  remove: (id) => api.delete(`/buddies/me/documents/${id}`),

  /** Downloads a protected file with the session token (an img tag cannot send one). */
  fetchBlob: (path) => api.get(path, { responseType: 'blob' }).then((r) => r.data),

  /** Opens a protected document in a new tab. The tab is opened first so popup blockers allow it. */
  async view(documentId) {
    const tab = window.open('', '_blank');
    try {
      const blob = await documentsApi.fetchBlob(contentPath(documentId));
      const url = URL.createObjectURL(blob);
      if (tab) tab.location.href = url;
      else window.location.assign(url);
      // Give the tab time to load the file before the temporary URL is released.
      setTimeout(() => URL.revokeObjectURL(url), 60000);
    } catch (err) {
      if (tab) tab.close();
      throw err;
    }
  },
};
