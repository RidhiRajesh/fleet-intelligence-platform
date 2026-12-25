import { Fragment } from 'react';
import { Link } from 'react-router-dom';
import { ChevronRight } from 'lucide-react';

export function PageHeader({ title, description, breadcrumbs = [], actions = null }) {
  return (
    <header className="page-header">
      {breadcrumbs.length > 0 && (
        <nav aria-label="Breadcrumb" className="breadcrumb">
          {breadcrumbs.map((crumb, index) => {
            const isLast = index === breadcrumbs.length - 1;
            return (
              <Fragment key={`${crumb.label}-${index}`}>
                {index > 0 && (
                  <ChevronRight
                    size={13}
                    strokeWidth={1.75}
                    className="breadcrumb__separator"
                    aria-hidden="true"
                  />
                )}
                {isLast || !crumb.to ? (
                  <span
                    className={isLast ? 'breadcrumb__current' : undefined}
                    aria-current={isLast ? 'page' : undefined}
                  >
                    {crumb.label}
                  </span>
                ) : (
                  <Link to={crumb.to} className="breadcrumb__link">
                    {crumb.label}
                  </Link>
                )}
              </Fragment>
            );
          })}
        </nav>
      )}

      <div className="page-header__row">
        <div className="page-header__heading">
          <h1 className="page-header__title">{title}</h1>
          {description && <p className="page-header__description">{description}</p>}
        </div>
        {actions && <div className="page-header__actions">{actions}</div>}
      </div>
    </header>
  );
}
