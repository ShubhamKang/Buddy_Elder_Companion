import React, { useState } from 'react';
import Avatar from './ui/Avatar';
import { documentsApi } from '../api/documents';
import { errorMessage } from '../utils/format';

const KINDS = { 'image/jpeg': 'JPEG', 'image/png': 'PNG', 'application/pdf': 'PDF' };
const formatSize = (bytes) => (bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`);
const detail = (d) => `${KINDS[d.contentType] || 'File'}, ${formatSize(d.sizeBytes)}`;

/**
 * One pending buddy for the admin to review: their details and the evidence they uploaded.
 * Approving needs a photo and an ID proof, the same rule the server enforces.
 */
export default function VerificationCard({ v, onDecide }) {
  const [error, setError] = useState('');
  const documents = v.documents || [];
  const photo = documents.find((d) => d.type === 'PHOTO');
  const idProof = documents.find((d) => d.type === 'ID_PROOF');
  const supporting = documents.filter((d) => d.type === 'SUPPORTING');
  const canApprove = Boolean(photo && idProof);

  const view = async (d, name) => {
    setError('');
    try {
      await documentsApi.view(d.id);
    } catch (err) {
      setError(errorMessage(err, `Could not open ${name}.`));
    }
  };

  const documentRow = (d, name) => (
    <div className="ui-row ui-between" key={d.id} style={{ padding: '6px 0' }}>
      <div className="ui-col ui-grow" style={{ minWidth: 0 }}>
        <div className="ui-strong ui-clip">{name}</div>
        <div className="ui-small ui-muted">{detail(d)}</div>
      </div>
      <button type="button" className="ui-btn ui-btn-sm" aria-label={`View ${name}`} onClick={() => view(d, name)}>View</button>
    </div>
  );

  return (
    <div className="ui-card">
      <div className="ui-row">
        <Avatar name={v.fullName} photoOf={v.userId} />
        <div className="ui-grow">
          <div className="ui-strong">{v.fullName}</div>
          <div className="ui-small ui-muted" style={{ fontSize: 13 }}>{v.yearsExperience ?? 0} yrs experience</div>
        </div>
      </div>
      {v.skills && (
        <div className="ad-pills">
          {v.skills.split(',').map((s) => s.trim()).filter(Boolean).map((s) => (
            <span key={s} className="ad-pill">{s}</span>
          ))}
        </div>
      )}

      <div className="ui-divider" />
      <div className="ui-small ui-strong">Evidence</div>
      <div className="ui-row ui-between" style={{ padding: '6px 0' }}>
        <span>Profile photo</span>
        <span className={photo ? 'ui-small ui-muted' : 'ui-small ui-strong'}>{photo ? 'Uploaded' : 'Missing'}</span>
      </div>
      {idProof ? documentRow(idProof, idProof.label || 'ID proof') : (
        <div className="ui-row ui-between" style={{ padding: '6px 0' }}>
          <span>ID proof</span>
          <span className="ui-small ui-strong">Missing</span>
        </div>
      )}
      {supporting.length ? supporting.map((d) => documentRow(d, d.label || 'Supporting document')) : (
        <div className="ui-small ui-muted" style={{ padding: '6px 0' }}>No supporting documents.</div>
      )}
      {error ? <div className="ui-small" role="alert" style={{ color: '#b91c1c' }}>{error}</div> : null}

      {!canApprove ? <div className="ui-small ui-muted" id={`need-${v.userId}`}>Approval needs a profile photo and an ID proof.</div> : null}
      <div className="ui-btn-group" style={{ marginTop: 12 }}>
        <button type="button" className="ui-btn ui-btn-success" style={{ minHeight: 44 }} disabled={!canApprove}
          aria-describedby={!canApprove ? `need-${v.userId}` : undefined} onClick={() => onDecide(true)}>
          Approve
        </button>
        <button type="button" className="ui-btn ui-btn-danger" style={{ minHeight: 44 }} onClick={() => onDecide(false)}>
          Reject
        </button>
      </div>
    </div>
  );
}
