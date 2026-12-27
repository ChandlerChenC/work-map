import type { ReactNode } from 'react';
import Logo from './Logo';
import { useBrand } from '../brand/BrandContext';

const highlights = [
  { title: '思维导图式协作', text: '团队 → 版本 → 成员 → 任务，一屏看清全部进展。' },
  { title: '跨版本任务延续', text: '快照锁定 + 链式克隆，历史不被篡改，工作不丢失。' },
  { title: '零依赖单体部署', text: '单个 JAR + 内置 SQLite，无需 Docker 与外部数据库。' },
];

export default function AuthLayout({
  title,
  subtitle,
  children,
  footer,
}: {
  title: string;
  subtitle?: ReactNode;
  children: ReactNode;
  footer?: ReactNode;
}) {
  const { systemTitle } = useBrand();
  return (
    <div className="auth-page">
      <aside className="auth-aside">
        <Logo />
        <div className="auth-aside-body">
          <h1>
            让团队协作
            <br />
            像看地图一样直观
          </h1>
          <p className="auth-aside-lead">
            扁平化任务可视化与进度追踪工作台，为中小研发团队而生的轻量协作系统。
          </p>
          <ul className="auth-highlights">
            {highlights.map((h) => (
              <li key={h.title}>
                <span className="highlight-check">✓</span>
                <div>
                  <strong>{h.title}</strong>
                  <p>{h.text}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>
        <div className="auth-aside-foot">{systemTitle} · 本地部署 · 数据完全自持</div>
      </aside>
      <main className="auth-main">
        <div className="auth-card">
          <header className="auth-card-head">
            <h2>{title}</h2>
            {subtitle && <p>{subtitle}</p>}
          </header>
          {children}
          {footer && <div className="auth-card-foot">{footer}</div>}
        </div>
      </main>
    </div>
  );
}