import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../components/ui/PageHeader';
import BottomNavBar from '../components/BottomNavBar';
import Avatar from '../components/ui/Avatar';
import ConfirmModal from '../components/ui/ConfirmModal';
import { Banner, ListSkeleton, Spinner } from '../components/ui/States';
import { useToast } from '../components/ui/Toast';
import { useAuth } from '../auth/AuthContext';
import { documentsApi, photoPath } from '../api/documents';
import { profilesApi } from '../api/profiles';
import { invalidateBlob } from '../hooks/useAuthedBlob';
import { errorMessage } from '../utils/format';

const MAX_BYTES = 5 * 1024 * 1024;
const MAX_SUPPORTING = 5;
const ALLOWED = ['image/jpeg', 'image/png', 'application/pdf'];
const KINDS = { 'image/jpeg': 'JPEG', 'image/png': 'PNG', 'application/pdf': 'PDF' };

const formatSize = (bytes) => (bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`);
const describe = (d) => `${KINDS[d.contentType] || 'File'}, ${formatSize(d.sizeBytes)}`;

function StatusBanner({ profile }) {
  if (!profile) {
    return (
      <Banner type="info" icon={null}>
        Complete your profile so an admin can review your documents.{' '}
        <Link to="/buddy-info" className="ui-strong">Complete profile</Link>
      </Banner>
    );
  }
  if (profile.verificationStatus === 'APPROVED') {
    return <Banner type="ok" icon={null}>Your documents are approved.</Banner>;
  }
  if (profile.verificationStatus === 'REJECTED') {
    return (
      <Banner type="error" icon={null}>
        <div><strong>Your documents were not approved.</strong></div>
        {profile.verificationNote ? <div>Note from the admin: {profile.verificationNote}</div> : null}
        <div>Upload new documents to ask for another review.</div>
      </Banner>
    );
  }
  return <Banner type="info" icon={null}>Your documents are waiting for review.</Banner>;
}

export default function BuddyDocuments() {
  const { user } = useAuth();
  const { toast } = useToast();
  const [documents, setDocuments] = useState([]);
  const [profile, setProfile] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState('');
  const [idLabel, setIdLabel] = useState('');
  const [supportingLabel, setSupportingLabel] = useState('');
  const [toDelete, setToDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);
  const photoInput = useRef(null);
  const idInput = useRef(null);
  const supportingInput = useRef(null);

  const load = useCallback(async () => {
    try {
      const [docs, mine] = await Promise.all([
        documentsApi.list(),
        profilesApi.getMyBuddyProfile().catch((err) => {
          if (err?.response?.status === 404) return null;
          throw err;
        }),
      ]);
      setDocuments(docs || []);
      setProfile(mine);
      setLoadError('');
    } catch (err) {
      setLoadError(errorMessage(err, 'Could not load your documents.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const photo = documents.find((d) => d.type === 'PHOTO');
  const idProof = documents.find((d) => d.type === 'ID_PROOF');
  const supporting = documents.filter((d) => d.type === 'SUPPORTING');
  const atLimit = supporting.length >= MAX_SUPPORTING;

  const send = async (event, type, label, resetLabel) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    setError('');
    if (!ALLOWED.includes(file.type)) {
      setError('Only JPEG, PNG or PDF files are accepted.');
      return;
    }
    if (file.size > MAX_BYTES) {
      setError('Files can be at most 5 MB.');
      return;
    }
    setBusy(type);
    try {
      await documentsApi.upload({ type, label: label.trim() || undefined, file });
      if (type === 'PHOTO' && user?.id) invalidateBlob(photoPath(user.id));
      resetLabel?.();
      toast('Document uploaded.', 'success');
      await load();
    } catch (err) {
      setError(errorMessage(err, 'Could not upload the file.'));
    } finally {
      setBusy('');
    }
  };

  const view = async (d) => {
    setError('');
    try {
      await documentsApi.view(d.id);
    } catch (err) {
      setError(errorMessage(err, 'Could not open the document.'));
    }
  };

  const confirmDelete = async () => {
    setDeleting(true);
    try {
      await documentsApi.remove(toDelete.id);
      toast('Document deleted.', 'success');
      setToDelete(null);
      await load();
    } catch (err) {
      setError(errorMessage(err, 'Could not delete the document.'));
      setToDelete(null);
    } finally {
      setDeleting(false);
    }
  };

  const nameOf = (d) => d.label || 'Document';

  return (
    <div className="ui-page">
      <PageHeader title="Verification documents" backTo="/buddy-dashboard" />
      <div className="ui-container ui-stack">
        {loading ? <ListSkeleton rows={3} height={96} /> : null}
        {loadError ? (
          <Banner type="error">
            {loadError} <button type="button" className="ui-btn ui-btn-sm" onClick={load}>Retry</button>
          </Banner>
        ) : null}

        {!loading && !loadError ? (
          <>
            <p className="ui-small ui-muted">
              An admin approves you after seeing a photo of you and an ID proof. Files can be JPEG, PNG or PDF, up to 5 MB.
            </p>
            <StatusBanner profile={profile} />
            {error ? <Banner type="error" icon={null}>{error}</Banner> : null}

            <section className="ui-card" aria-label="Profile photo">
              <div className="ui-card-title">Profile photo</div>
              <div className="ui-row">
                {photo && user?.id ? <Avatar name="You" size="lg" photoOf={user.id} /> : null}
                <div className="ui-col ui-grow">
                  <div className="ui-strong">{photo ? 'Uploaded' : 'Not uploaded yet'}</div>
                  <div className="ui-small ui-muted">A clear photo of your face. Elders see it when choosing a buddy.</div>
                </div>
                <button type="button" className="ui-btn ui-btn-primary ui-btn-sm" disabled={busy === 'PHOTO'} onClick={() => photoInput.current.click()}>
                  {busy === 'PHOTO' ? <Spinner /> : photo ? 'Replace photo' : 'Upload photo'}
                </button>
                <input ref={photoInput} type="file" hidden aria-label="Photo file" accept="image/jpeg,image/png"
                  onChange={(e) => send(e, 'PHOTO', '')} />
              </div>
            </section>

            <section className="ui-card" aria-label="ID proof">
              <div className="ui-card-title">ID proof</div>
              <p className="ui-small ui-muted">
                Aadhaar card or another government ID. Only you and the admins can see it. You can hide the first 8 digits of an Aadhaar number.
              </p>
              <div className="ui-field">
                <label className="ui-label" htmlFor="id-label">Document name (optional)</label>
                <input id="id-label" className="ui-input" maxLength={100} placeholder="For example, Aadhaar card" aria-label="ID proof label"
                  value={idLabel} onChange={(e) => setIdLabel(e.target.value)} />
              </div>
              <div className="ui-row">
                <div className="ui-col ui-grow">
                  <div className="ui-strong">{idProof ? 'Uploaded' : 'Not uploaded yet'}</div>
                  {idProof ? <div className="ui-small ui-muted">{idProof.label ? `${idProof.label}, ` : ''}{describe(idProof)}</div> : null}
                </div>
                {idProof ? (
                  <button type="button" className="ui-btn ui-btn-sm" onClick={() => view(idProof)} aria-label={`View ${nameOf(idProof)}`}>View</button>
                ) : null}
                <button type="button" className="ui-btn ui-btn-primary ui-btn-sm" disabled={busy === 'ID_PROOF'} onClick={() => idInput.current.click()}>
                  {busy === 'ID_PROOF' ? <Spinner /> : idProof ? 'Replace ID proof' : 'Upload ID proof'}
                </button>
                <input ref={idInput} type="file" hidden aria-label="ID proof file" accept="image/jpeg,image/png,application/pdf"
                  onChange={(e) => send(e, 'ID_PROOF', idLabel, () => setIdLabel(''))} />
              </div>
            </section>

            <section className="ui-card" aria-label="Supporting documents">
              <div className="ui-card-title">Supporting documents</div>
              <p className="ui-small ui-muted">
                Anything that shows you are able to work, such as a certificate or a police verification letter.
              </p>
              {supporting.length === 0 ? <div className="ui-small ui-muted">None uploaded yet.</div> : null}
              <div className="ui-list">
                {supporting.map((d) => (
                  <div key={d.id} className="ui-row ui-between" style={{ padding: '8px 0' }}>
                    <div className="ui-col ui-grow" style={{ minWidth: 0 }}>
                      <div className="ui-strong ui-clip">{nameOf(d)}</div>
                      <div className="ui-small ui-muted">{describe(d)}</div>
                    </div>
                    <button type="button" className="ui-btn ui-btn-sm" onClick={() => view(d)} aria-label={`View ${nameOf(d)}`}>View</button>
                    <button type="button" className="ui-btn ui-btn-sm" onClick={() => setToDelete(d)} aria-label={`Delete ${nameOf(d)}`}>Delete</button>
                  </div>
                ))}
              </div>
              {atLimit ? (
                <div className="ui-small ui-muted">You have reached the limit of {MAX_SUPPORTING} supporting documents.</div>
              ) : null}
              <div className="ui-field" style={{ marginTop: 12 }}>
                <label className="ui-label" htmlFor="supporting-label">Document name (optional)</label>
                <input id="supporting-label" className="ui-input" maxLength={100} placeholder="For example, Police verification" aria-label="Supporting document label"
                  value={supportingLabel} disabled={atLimit} onChange={(e) => setSupportingLabel(e.target.value)} />
              </div>
              <button type="button" className="ui-btn ui-btn-sm" disabled={atLimit || busy === 'SUPPORTING'} onClick={() => supportingInput.current.click()}>
                {busy === 'SUPPORTING' ? <Spinner /> : 'Add document'}
              </button>
              <input ref={supportingInput} type="file" hidden disabled={atLimit} aria-label="Supporting document file" accept="image/jpeg,image/png,application/pdf"
                onChange={(e) => send(e, 'SUPPORTING', supportingLabel, () => setSupportingLabel(''))} />
            </section>
          </>
        ) : null}
      </div>

      <ConfirmModal
        open={Boolean(toDelete)}
        title="Delete this document?"
        text={toDelete ? `${nameOf(toDelete)} will be removed. You can upload it again later.` : ''}
        confirmLabel="Delete document"
        danger
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setToDelete(null)}
      />
      <BottomNavBar />
    </div>
  );
}
