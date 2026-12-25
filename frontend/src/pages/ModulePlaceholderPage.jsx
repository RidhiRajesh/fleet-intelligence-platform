import { Link } from 'react-router-dom';
import { ArrowLeft } from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';

export function ModulePlaceholderPage({ item }) {
  const Icon = item.icon;

  return (
    <>
      <PageHeader
        title={item.label}
        description={item.description}
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: item.section },
          { label: item.label },
        ]}
        actions={
          <Link to="/" className="btn btn--secondary">
            <ArrowLeft size={15} strokeWidth={1.75} aria-hidden="true" />
            Back to Overview
          </Link>
        }
      />

      <section className="panel" aria-labelledby="placeholder-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <Icon size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="placeholder-heading" className="panel__title">
              {item.label} Module
            </h2>
          </div>
          <span className="status-badge status-badge--warning">Placeholder</span>
        </div>

        <div className="panel__body">
          <div className="empty-region">
            <Icon size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
            <h3 className="empty-region__title">Not yet implemented</h3>
            <p className="empty-region__text">
              This route reserves the navigation entry and layout frame for the {item.label}{' '}
              module defined in the SRS. Functionality, data models, and UI workflows will be built
              in subsequent approved phases.
            </p>
          </div>

          <dl className="placeholder-meta-grid">
            <div className="meta-item">
              <dt className="meta-item__label">Route Path</dt>
              <dd className="meta-item__value mono">{item.path}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Navigation Section</dt>
              <dd className="meta-item__value">{item.section}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Implementation Status</dt>
              <dd className="meta-item__value">Phase 1 · Route Placeholder</dd>
            </div>
          </dl>
        </div>
      </section>
    </>
  );
}
