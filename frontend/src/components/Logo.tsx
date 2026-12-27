import { useBrand } from '../brand/BrandContext';

export default function Logo({ compact = false }: { compact?: boolean }) {
  const { systemTitle } = useBrand();
  const monogram = systemTitle.trim().charAt(0) || 'W';
  return (
    <div className={`logo ${compact ? 'logo-compact' : ''}`}>
      <div className="logo-mark">
        <span>{monogram}</span>
        <i />
      </div>
      {!compact && (
        <div className="logo-copy">
          <strong title={systemTitle}>{systemTitle}</strong>
          <small>轻量协作工作地图</small>
        </div>
      )}
    </div>
  );
}