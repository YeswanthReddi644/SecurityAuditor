import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { NavLink, Navigate, Route, Routes, useNavigate, useParams } from 'react-router-dom';
import {
  Activity, AlertCircle, ArrowRight, Bell, CheckCircle2, ChevronDown,
  Code2, Download, GitBranch, History, LayoutDashboard, LockKeyhole,
  LogOut, Menu, Plus, RefreshCw, ScanSearch, Search, Settings,
  ShieldAlert, ShieldCheck, Trash2, X
} from 'lucide-react';
import { api, authStore, normalizeStatus } from './services/api';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import rehypeSanitize from 'rehype-sanitize';
import rehypeHighlight from 'rehype-highlight';

const nav = [
  { to: '/', label: 'Overview', icon: LayoutDashboard },
  { to: '/repositories', label: 'Repositories', icon: GitBranch },
  { to: '/new-scan', label: 'New scan', icon: ScanSearch },
  { to: '/history', label: 'Scan history', icon: History },
  { to: '/settings', label: 'Settings', icon: Settings }
];

const statusLabel = s => normalizeStatus(s);
const dateLabel = d => d ? new Date(d).toLocaleString() : '—';
const repoName = r => r?.name || r?.repositoryName || 'Repository';
const scanRepo = s => s?.repositoryName || s?.repository?.name || s?.repo || 'Repository';
const countFindings = s => Number(s?.findingCount ?? s?.findingsCount ?? s?.findings?.length ?? 0);

function Badge({ children, type = 'neutral' }) {
  return <span className={`badge ${String(type).toLowerCase()}`}>{children}</span>;
}

function Status({ status }) {
  const s = statusLabel(status);
  return (
    <Badge type={
      s === 'Completed' ? 'success' :
      s === 'Running' ? 'info' :
      s === 'Failed' ? 'danger' : 'neutral'
    }>
      {s}
    </Badge>
  );
}

function PageHeading({ eyebrow, title, description, actions }) {
  return (
    <div className="page-heading">
      <div>
        <div className="eyebrow">{eyebrow}</div>
        <h1>{title}</h1>
        <p>{description}</p>
      </div>
      {actions && <div className="heading-actions">{actions}</div>}
    </div>
  );
}

function Empty({ icon: Icon = AlertCircle, title, description, action }) {
  return (
    <div className="empty-state">
      <div className="empty-icon"><Icon size={22} /></div>
      <h3>{title}</h3>
      <p>{description}</p>
      {action}
    </div>
  );
}

function Modal({ title, onClose, children }) {
  return (
    <div className="modal-overlay" onMouseDown={e => e.target === e.currentTarget && onClose()}>
      <div className="modal">
        <div className="modal-header">
          <h3>{title}</h3>
          <button className="icon-btn" onClick={onClose} aria-label="Close">
            <X size={17} />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

function App() {
  const navigate = useNavigate();
  const [token, setToken] = useState(authStore.getToken());
  const [user, setUser] = useState(() => JSON.parse(localStorage.getItem('securescan_user') || 'null'));
  const [repos, setRepos] = useState([]);
  const [scans, setScans] = useState([]);
  const [showAdd, setShowAdd] = useState(false);
  const [repoUrl, setRepoUrl] = useState('');
  const [mobileOpen, setMobileOpen] = useState(false);
  const [toast, setToast] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [notifications, setNotifications] = useState([]);

  const notify = useCallback((message, type = 'success') => {
    setToast(message);
    setNotifications(n => [
      { id: Date.now(), message, type, at: new Date().toISOString() },
      ...n
    ].slice(0, 30));
    window.setTimeout(() => setToast(''), 3500);
  }, []);

  const loadRepositories = useCallback(async () => {
    if (!authStore.getToken()) return;
    setLoading(true);
    setError('');
    try {
      const data = await api.getRepositories();
      setRepos(Array.isArray(data) ? data : (data?.content || data?.repositories || []));
    } catch (e) {
      setError(e.message);
      setRepos([]);
    } finally {
      setLoading(false);
    }
  }, []);

  const loadHistory = useCallback(async list => {
    const source = list || repos;
    if (!source.length) return;

    try {
      const results = await Promise.allSettled(
        source.map(r => api.getScanHistory(r.id))
      );

      const merged = [];
      results.forEach((res, i) => {
        if (res.status === 'fulfilled' && Array.isArray(res.value)) {
          merged.push(...res.value);
        } else if (res.status === 'fulfilled' && Array.isArray(res.value?.content)) {
          merged.push(...res.value.content);
        }
      });

      merged.sort((a, b) => new Date(b.createdAt || 0) - new Date(a.createdAt || 0));
      setScans(merged);
    } catch (e) {
      setError(e.message);
    }
  }, [repos]);

  useEffect(() => {
    if (token) {
      loadRepositories();
    } else {
      setRepos([]);
      setScans([]);
    }
  }, [token, loadRepositories]);

  useEffect(() => {
    if (repos.length) loadHistory(repos);
  }, [repos, loadHistory]);

  useEffect(() => {
    if (!token) return;

    const active = scans.filter(s =>
      ['Running', 'Pending'].includes(statusLabel(s.status))
    );

    if (!active.length) return;

    const timer = setInterval(async () => {
      for (const s of active) {
        try {
          const fresh = await api.getScan(s.id);

          setScans(old => old.map(x => x.id === fresh.id ? fresh : x));

          if (statusLabel(fresh.status) === 'Completed') {
            notify(`Scan #${fresh.id} completed.`);
          }
        } catch {
          // Temporary network errors are ignored; next poll will retry.
        }
      }
    }, 10000);

    return () => clearInterval(timer);
  }, [token, scans, notify]);

  const logout = () => {
    authStore.clear();
    localStorage.removeItem('securescan_user');
    setToken(null);
    setUser(null);
    notify('You have signed out.');
    navigate('/login');
  };

  const addRepository = async () => {
    if (!/^https:\/\/github\.com\/[\w.-]+\/[\w.-]+(?:\.git)?\/?$/.test(repoUrl.trim())) {
      notify('Enter a valid public or accessible GitHub repository URL.', 'error');
      return;
    }

    setLoading(true);
    try {
      await api.addRepository({ url: repoUrl.trim() });
      setRepoUrl('');
      setShowAdd(false);
      await loadRepositories();
      notify('Repository added.');
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setLoading(false);
    }
  };

  const startScan = async repo => {
    try {
      const scan = await api.startScan({ repositoryId: repo.id });
      setScans(old => [scan, ...old.filter(x => x.id !== scan.id)]);
      notify(`Scan #${scan.id} started.`);
      navigate(`/scan/${scan.id}`);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const authDone = async profile => {
    let current = profile;
    try {
      current = await api.getProfile();
    } catch {
      // Profile endpoint may need the manual backend addition.
    }

    setUser(current);
    localStorage.setItem('securescan_user', JSON.stringify(current));
    setToken(authStore.getToken());
    navigate('/');
  };

  return (
    <div className="app-shell">
      {!token ? (
        <Routes>
          <Route path="/signup" element={<AuthPage signup onDone={authDone} notify={notify} />} />
          <Route path="*" element={<AuthPage onDone={authDone} notify={notify} />} />
        </Routes>
      ) : (
        <>
          <aside className={`sidebar ${mobileOpen ? 'open' : ''}`}>
            <div className="brand">
              <div className="brand-mark"><ShieldCheck size={22} /></div>
              <div>
                <strong>SecureScan<span> AI</span></strong>
                <small>SECURITY PLATFORM</small>
              </div>
              <button className="mobile-close icon-btn" onClick={() => setMobileOpen(false)}>
                <X size={18} />
              </button>
            </div>

            <div className="workspace">
              <div className="workspace-avatar">
                {(user?.name || 'S').slice(0, 1).toUpperCase()}
              </div>
              <div className="workspace-label">
                <strong>{user?.name || 'Workspace'}</strong>
                <span>{user?.email || 'Personal workspace'}</span>
              </div>
              <ChevronDown size={15} />
            </div>

            <div className="nav-caption">PLATFORM</div>
            <nav>
              {nav.slice(0, 4).map(item => (
                <NavLink
                  key={item.to}
                  to={item.to}
                  end={item.to === '/'}
                  onClick={() => setMobileOpen(false)}
                  className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
                >
                  <item.icon size={18} />
                  <span>{item.label}</span>
                </NavLink>
              ))}
            </nav>

            <div className="nav-caption tools-caption">PREFERENCES</div>
            <NavLink
              to="/settings"
              onClick={() => setMobileOpen(false)}
              className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
            >
              <Settings size={18} />
              <span>Settings</span>
            </NavLink>

            <div className="sidebar-bottom">
              <div className="upgrade-card">
                <div className="upgrade-icon"><LockKeyhole size={16} /></div>
                <strong>Security at a glance</strong>
                <p>Your code. Your control. Stay ahead of vulnerabilities.</p>
                <div className="upgrade-link" onClick={() => navigate('/settings')}>
                  Workspace settings <ArrowRight size={14} />
                </div>
              </div>

              <div className="profile">
                <div className="profile-avatar">
                  {(user?.name || 'U').split(' ').map(x => x[0]).join('').slice(0, 2).toUpperCase()}
                </div>
                <div className="profile-info">
                  <strong>{user?.name || 'Signed-in user'}</strong>
                  <span>{user?.email || 'Account'}</span>
                </div>
                <button className="icon-btn" onClick={logout} title="Sign out">
                  <LogOut size={16} />
                </button>
              </div>
            </div>
          </aside>

          <main className="main-area">
            <header className="topbar">
              <button className="mobile-menu icon-btn" onClick={() => setMobileOpen(true)}>
                <Menu size={19} />
              </button>
              <div className="breadcrumbs">
                <span>Workspace</span>
                <span className="crumb-slash">/</span>
                <strong>Security overview</strong>
              </div>
              <div className="topbar-actions">
                <button className="icon-btn notification" title="Notifications" onClick={() => navigate('/notifications')}>
                  <Bell size={18} />
                  {notifications.length > 0 && <i />}
                </button>
                <div className="top-avatar">{(user?.name || 'U').slice(0, 1).toUpperCase()}</div>
              </div>
            </header>

            {error && (
              <div className="toast error" role="alert">
                <AlertCircle size={17} />
                {error}
                <button className="icon-btn" onClick={() => setError('')}>
                  <X size={14} />
                </button>
              </div>
            )}

            <Routes>
              <Route
                path="/"
                element={
                  <Dashboard
                    repos={repos}
                    scans={scans}
                    onStart={startScan}
                    navigate={navigate}
                    loading={loading}
                    onRefresh={async () => {
                      await loadRepositories();
                      await loadHistory();
                    }}
                  />
                }
              />
              <Route
                path="/repositories"
                element={<Repositories repos={repos} onAdd={() => setShowAdd(true)} onStart={startScan} loading={loading} />}
              />
              <Route path="/new-scan" element={<NewScan repos={repos} onStart={startScan} />} />
              <Route path="/history" element={<HistoryPage scans={scans} navigate={navigate} />} />
              <Route path="/scan/:id" element={<ScanResults notify={notify} />} />
              <Route path="/settings" element={<SettingsPage user={user} setUser={setUser} notify={notify} logout={logout} />} />
              <Route path="/notifications" element={<NotificationsPage items={notifications} clear={() => setNotifications([])} />} />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>

            <footer className="footer">
              <span>© 2026 SecureScan AI</span>
              <span><span className="green-dot" /> Backend: {api.baseUrl}</span>
            </footer>
          </main>

          {showAdd && (
            <Modal title="Add a repository" onClose={() => setShowAdd(false)}>
              <p className="modal-desc">Connect a GitHub repository to your SecureScan workspace.</p>
              <label className="field-label">GitHub repository URL</label>
              <input
                className="text-input"
                placeholder="https://github.com/owner/repository"
                value={repoUrl}
                onChange={e => setRepoUrl(e.target.value)}
              />
              <div className="modal-actions">
                <button className="btn secondary" onClick={() => setShowAdd(false)}>Cancel</button>
                <button className="btn primary" disabled={loading} onClick={addRepository}>
                  <Plus size={15} />{loading ? 'Adding…' : 'Add repository'}
                </button>
              </div>
            </Modal>
          )}

          {toast && (
            <div className={`toast ${toast.toLowerCase().includes('fail') ? 'error' : ''}`}>
              <CheckCircle2 size={17} />{toast}
            </div>
          )}
        </>
      )}
    </div>
  );
}

function Dashboard({ repos, scans, onStart, navigate, loading, onRefresh }) {
  const completed = scans.filter(s => statusLabel(s.status) === 'Completed').length;
  const running = scans.filter(s => ['Running', 'Pending'].includes(statusLabel(s.status))).length;
  const [vulns, setVulns] = useState(0);

  useEffect(() => {
    let alive = true;
    Promise.all(
      scans
        .filter(s => statusLabel(s.status) === 'Completed')
        .map(s => api.getFindings(s.id).catch(() => []))
    ).then(all => {
      if (alive) setVulns(all.reduce((n, x) => n + (Array.isArray(x) ? x.length : 0), 0));
    });

    return () => { alive = false; };
  }, [scans]);

  return (
    <div className="page-content">
      <PageHeading
        eyebrow="MONITORING CENTER"
        title="Security overview"
        description="Your code security posture, at a glance."
        actions={
          <>
            <button className="btn secondary" onClick={onRefresh}><RefreshCw size={15} /> Refresh</button>
            <button className="btn secondary" onClick={() => navigate('/repositories')}><GitBranch size={15} /> Repositories</button>
            <button className="btn primary" onClick={() => navigate('/new-scan')}><ScanSearch size={15} /> New scan</button>
          </>
        }
      />

      <div className="welcome-banner">
        <div className="welcome-content">
          <div className="banner-pill">✦ AI-POWERED CODE SECURITY</div>
          <h2>Build securely.<br /><span>Ship confidently.</span></h2>
          <p>Identify vulnerabilities early and turn security findings into actionable fixes.</p>
          <button className="banner-btn" onClick={() => navigate('/new-scan')}>
            Run a security scan <ArrowRight size={15} />
          </button>
        </div>
        <div className="banner-art">
          <div className="orbit orbit-one" />
          <div className="orbit orbit-two" />
          <div className="shield-graphic"><ShieldCheck size={76} /></div>
          <div className="floating-chip chip-one">Code protected</div>
          <div className="floating-chip chip-two">AI analysis</div>
        </div>
      </div>

      <div className="section-title-row">
        <div><h2>Workspace metrics</h2><p>Live data retrieved from your backend</p></div>
        <span className="period-label"><Activity size={14} /> All time</span>
      </div>

      <div className="metric-grid">
        <Metric icon={GitBranch} label="Repositories" value={repos.length} change="Connected repositories" />
        <Metric icon={ScanSearch} label="Total scans" value={scans.length} change={`${completed} completed · ${running} active`} />
        <Metric icon={ShieldAlert} label="Findings" value={vulns} change="Across completed scans" />
        <Metric icon={CheckCircle2} label="Completed scans" value={completed} change="Verified scan records" />
      </div>

      <section className="panel">
        <div className="panel-header">
          <div><h3>Recent scans</h3><p>Latest repository security activity</p></div>
          <button className="text-action" onClick={() => navigate('/history')}>View history <ArrowRight size={14} /></button>
        </div>
        <ScanTable scans={scans.slice(0, 6)} navigate={navigate} />
        {!scans.length && (
          <Empty
            icon={History}
            title="No scans yet"
            description="Add a repository and start your first security scan."
            action={<button className="btn primary" onClick={() => navigate('/new-scan')}>Start a scan</button>}
          />
        )}
      </section>

      <section className="panel">
        <div className="panel-header">
          <div><h3>Repositories</h3><p>Your connected codebases</p></div>
          <button className="text-action" onClick={() => navigate('/repositories')}>View repositories <ArrowRight size={14} /></button>
        </div>
        <div className="repo-grid">
          {repos.slice(0, 3).map(r => <RepositoryCard key={r.id} repo={r} onStart={onStart} />)}
        </div>
        {!repos.length && <Empty icon={GitBranch} title="No repositories connected" description="Connect a GitHub repository to begin." />}
      </section>
    </div>
  );
}

function Metric({ icon: Icon, label, value, change }) {
  return (
    <div className="metric-card">
      <div className="metric-icon blue"><Icon size={18} /></div>
      <div className="metric-label">{label}</div>
      <div className="metric-value">{value}</div>
      <div className="metric-change">{change}</div>
    </div>
  );
}

function RepositoryCard({ repo, onStart }) {
  return (
    <div className="repo-card">
      <div className="repo-card-top">
        <div className="repo-icon large"><Code2 size={18} /></div>
        <Badge>Connected</Badge>
      </div>
      <h3>{repoName(repo)}</h3>
      <p className="repo-owner"><span><GitBranch size={12} />{repo.owner || 'GitHub'}</span></p>
      <div className="repo-card-divider" />
      <div className="repo-card-bottom">
        <div><small>Added</small><strong>{dateLabel(repo.createdAt)}</strong></div>
      </div>
      <button className="repo-scan-btn" onClick={() => onStart(repo)}>
        <ScanSearch size={14} /> Scan repository <ArrowRight size={14} />
      </button>
    </div>
  );
}

function Repositories({ repos, onAdd, onStart, loading }) {
  const [query, setQuery] = useState('');
  const filtered = useMemo(
    () => repos.filter(r => `${repoName(r)} ${r.owner || ''} ${r.url || ''}`.toLowerCase().includes(query.toLowerCase())),
    [repos, query]
  );

  return (
    <div className="page-content">
      <PageHeading
        eyebrow="YOUR CODEBASE"
        title="Repositories"
        description="Manage the codebases connected to your security workspace."
        actions={<button className="btn primary" onClick={onAdd}><Plus size={15} /> Add repository</button>}
      />
      <div className="toolbar">
        <div className="search-box search-field">
          <Search size={15} />
          <input placeholder="Search repositories…" value={query} onChange={e => setQuery(e.target.value)} />
        </div>
      </div>
      {loading && <p>Loading repositories…</p>}
      <div className="repo-grid repo-grid-full">
        {filtered.map(r => <RepositoryCard key={r.id} repo={r} onStart={onStart} />)}
      </div>
      {!filtered.length && !loading && (
        <Empty
          icon={GitBranch}
          title="No repositories found"
          description={query ? 'Try a different search.' : 'Add a GitHub repository to start scanning.'}
          action={<button className="btn primary" onClick={onAdd}>Add repository</button>}
        />
      )}
    </div>
  );
}

function NewScan({ repos, onStart }) {
  const [repo, setRepo] = useState('');

  useEffect(() => {
    if (!repo && repos.length) setRepo(String(repos[0].id));
  }, [repos, repo]);

  const selected = repos.find(r => String(r.id) === repo);

  return (
    <div className="page-content">
      <PageHeading
        eyebrow="SECURITY ANALYSIS"
        title="Start a new scan"
        description="Choose a connected GitHub repository to start analyzing its code."
      />
      <div className="scan-setup panel">
        <div className="setup-step">
          <div className="step-number">01</div>
          <div><h3>Select repository</h3><p>Choose which codebase you want to scan.</p></div>
        </div>
        <label className="field-label">Repository</label>
        <select className="text-input" value={repo} onChange={e => setRepo(e.target.value)}>
          <option value="">Select a repository</option>
          {repos.map(r => <option value={r.id} key={r.id}>{r.owner}/{repoName(r)}</option>)}
        </select>
        <div className="setup-step branch-step">
          <div className="step-number">02</div>
          <div><h3>Configure scan</h3><p>The backend triggers the configured Semgrep GitHub Actions workflow.</p></div>
        </div>
        <div className="scan-config">
          <div className="config-row">
            <div className="config-icon"><GitBranch size={16} /></div>
            <div><small>Repository</small><strong>{selected ? `${selected.owner}/${repoName(selected)}` : 'Choose a repository'}</strong></div>
          </div>
          <div className="config-row">
            <div className="config-icon purple"><ShieldCheck size={16} /></div>
            <div><small>Scanner</small><strong>Semgrep</strong></div>
          </div>
        </div>
        <button className="btn primary" disabled={!selected} onClick={() => selected && onStart(selected)}>
          <ScanSearch size={16} /> Start security scan
        </button>
        {!repos.length && <p className="scan-note">You need to add a repository before starting a scan.</p>}
      </div>
    </div>
  );
}

function ScanTable({ scans, navigate }) {
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr><th>SCAN</th><th>REPOSITORY</th><th>STATUS</th><th>CREATED</th><th></th></tr>
        </thead>
        <tbody>
          {scans.map(s => (
            <tr key={s.id}>
              <td><strong className="scan-id">#{s.id}</strong></td>
              <td>{scanRepo(s)}</td>
              <td><Status status={s.status} /></td>
              <td>{dateLabel(s.createdAt)}</td>
              <td><button className="text-action" onClick={() => navigate(`/scan/${s.id}`)}>Details <ArrowRight size={13} /></button></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function HistoryPage({ scans, navigate }) {
  const [filter, setFilter] = useState('All scans');
  const list = filter === 'All scans' ? scans : scans.filter(s => statusLabel(s.status) === filter);

  const exportCsv = () => {
    const rows = [
      ['Scan ID', 'Repository', 'Status', 'Created', 'Completed'],
      ...list.map(s => [s.id, scanRepo(s), statusLabel(s.status), s.createdAt || '', s.completedAt || ''])
    ];
    const csv = rows.map(r => r.map(v => `"${String(v ?? '').replaceAll('"', '""')}"`).join(',')).join('\n');
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
    a.download = 'securescan-history.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  };

  return (
    <div className="page-content">
      <PageHeading
        eyebrow="AUDIT TRAIL"
        title="Scan history"
        description="Review previous scans and revisit security findings."
        actions={<button className="btn secondary" onClick={exportCsv}><Download size={15} /> Export CSV</button>}
      />
      <div className="toolbar">
        <div className="filter-tabs">
          {['All scans', 'Completed', 'Running', 'Failed', 'Pending'].map(f => (
            <button key={f} className={filter === f ? 'selected' : ''} onClick={() => setFilter(f)}>{f}</button>
          ))}
        </div>
      </div>
      <div className="panel history-panel">
        <ScanTable scans={list} navigate={navigate} />
        {!list.length && <Empty icon={History} title="No scan records" description="Scan history will appear here after you run a repository scan." />}
      </div>
    </div>
  );
}

/* UPDATED SCAN RESULTS COMPONENT WITH ANIMATION */

function ScanResults({ notify }) {
  const { id } = useParams();
  const [scan, setScan] = useState(null);
  const [findings, setFindings] = useState([]);
  const [busy, setBusy] = useState(true);
  const [query, setQuery] = useState('');
  const [severity, setSeverity] = useState('All severities');
  const [expanded, setExpanded] = useState({});

  const refresh = useCallback(async () => {
    try {
      const s = await api.getScan(id);
      setScan(s);

      if (normalizeStatus(s.status) === 'Completed') {
        const f = await api.getFindings(id);
        setFindings(Array.isArray(f) ? f : []);
      } else {
        setFindings([]);
      }
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setBusy(false);
    }
  }, [id, notify]);

  useEffect(() => {
    refresh();
    const t = setInterval(refresh, 12000);
    return () => clearInterval(t);
  }, [refresh]);

  const currentStatus = normalizeStatus(scan?.status);
  const isScanActive = ['Pending', 'Running'].includes(currentStatus);

  const grouped = useMemo(() => {
    const map = new Map();

    findings.forEach(f => {
      const key = `${f.ruleId || f.message || 'finding'}::${f.filePath || 'unknown'}`;

      if (!map.has(key)) {
        map.set(key, { ...f, items: [], lineSet: new Set() });
      }

      const g = map.get(key);
      g.items.push(f);

      const start = f.startLine ?? '—';
      const end = f.endLine ?? start;
      g.lineSet.add(start === end ? String(start) : `${start}–${end}`);
    });

    return [...map.values()].map(g => ({
      ...g,
      locations: [...g.lineSet],
      count: g.items.length
    }));
  }, [findings]);

  const filtered = grouped.filter(f => {
    const text = `${f.ruleId || ''} ${f.message || ''} ${f.filePath || ''} ${f.cwe || ''}`.toLowerCase();

    return text.includes(query.toLowerCase()) &&
      (severity === 'All severities' || String(f.severity || '').toLowerCase() === severity.toLowerCase());
  });

  const exportReport = () => {
    const rows = [
      ['Severity', 'Rule', 'Message', 'File', 'Affected lines', 'CWE', 'AI explanation'],
      ...filtered.map(f => [
        f.severity,
        f.ruleId,
        f.message,
        f.filePath,
        f.locations.join('; '),
        f.cwe,
        f.aiExplanation
      ])
    ];

    const csv = rows.map(r => r.map(v => `"${String(v ?? '').replaceAll('"', '""')}"`).join(',')).join('\n');
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
    a.download = `scan-${id}-findings.csv`;
    a.click();
    URL.revokeObjectURL(a.href);
  };

  return (
    <div className="page-content">
      <button className="text-action" onClick={() => history.back()}>← Back</button>

      <PageHeading
        eyebrow={`SCAN #${id}`}
        title="Scan results"
        description={scan ? `${scan.repositoryName || 'Repository'} · Created ${dateLabel(scan.createdAt)}` : 'Loading scan details…'}
        actions={
          <>
            <Status status={scan?.status} />
            <button className="btn secondary" onClick={refresh}><RefreshCw size={14} /> Refresh</button>
            <button className="btn secondary" onClick={exportReport}><Download size={14} /> Export CSV</button>
          </>
        }
      />

      {busy && <p>Loading scan…</p>}

      {/* ANIMATION: shown while backend status is Pending or Running */}
      {scan && isScanActive && (
        <div className="scan-progress-card">
          <div className="scan-animation-header">
            <div className="scan-pulse-icon">
              <RefreshCw size={23} />
            </div>

            <div className="scan-animation-title">
              <h3>Security scan in progress</h3>
              <p>
                {currentStatus === 'Pending'
                  ? 'Your scan is queued and waiting to start...'
                  : 'SecureScan AI is analyzing your repository...'}
              </p>
            </div>

            <span className="scan-live-badge">LIVE</span>
          </div>

          <div className="scan-progress-track">
            <div className="scan-progress-indicator" />
          </div>

          <div className="scan-stages">
            <div className={`scan-stage ${currentStatus === 'Running' ? 'active' : ''}`}>
              <span className="stage-dot" />
              Repository analysis
            </div>

            <div className={`scan-stage ${currentStatus === 'Running' ? 'active' : ''}`}>
              <span className="stage-dot" />
              Security rule execution
            </div>

            <div className="scan-stage">
              <span className="stage-dot" />
              Generating vulnerability report
            </div>
          </div>

          <p className="scan-progress-note">
            Please wait while the backend processes your security scan.
            This page checks for updates automatically.
          </p>
        </div>
      )}

      {scan && currentStatus === 'Failed' && (
        <div className="running-banner">
          <AlertCircle size={18} />
          <div>
            <strong>Scan failed</strong>
            <p>Check the backend and GitHub Actions workflow logs.</p>
          </div>
        </div>
      )}

      <div className="toolbar">
        <div className="search-box search-field">
          <Search size={15} />
          <input
            placeholder="Search findings…"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
        </div>

        <select className="text-input" value={severity} onChange={e => setSeverity(e.target.value)}>
          <option>All severities</option>
          {['Critical', 'High', 'Medium', 'Low', 'Info', 'Warning', 'Error'].map(x => (
            <option key={x}>{x}</option>
          ))}
        </select>
      </div>

      <div className="panel">
        <div className="panel-header">
          <div>
            <h3>Security findings ({filtered.length}{filtered.length !== findings.length ? ` groups · ${findings.length} occurrences` : ''})</h3>
            <p>Findings returned by the backend, grouped by rule and file</p>
          </div>
        </div>

        {filtered.length ? (
          <div className="finding-list">
            {filtered.map((f, index) => {
              const open = !!expanded[index];
              const explanation = f.aiExplanation || f.items.find(x => x.aiExplanation)?.aiExplanation || '';

              return (
                <article className="finding-item" key={`${f.ruleId}-${f.filePath}-${index}`}>
                  <div className="finding-top">
                    <Badge type={String(f.severity || '').toLowerCase()}>{f.severity || 'Unknown'}</Badge>
                    <strong>{f.ruleId || 'Security finding'}</strong>
                    {f.count > 1 && <Badge type="info">{f.count} occurrences</Badge>}
                  </div>

                  <p>{f.message || 'No finding description was provided by the scanner.'}</p>
                  <small>
                    {f.filePath || 'Unknown file'} · Lines {f.locations.join(', ')} · {f.cwe || 'CWE unavailable'}
                  </small>

                  {explanation && (
                    <div className="ai-explanation">
                      <div className="ai-explanation-heading">
                        <strong>AI explanation</strong>
                        <button
                          className="text-action"
                          onClick={() => setExpanded(v => ({ ...v, [index]: !v[index] }))}
                        >
                          {open ? 'Show less' : 'Read explanation'}
                        </button>
                      </div>

                      {open ? (
                        <div className="markdown-content">
                          <ReactMarkdown
                            remarkPlugins={[remarkGfm]}
                            rehypePlugins={[rehypeSanitize, rehypeHighlight]}
                          >
                            {explanation}
                          </ReactMarkdown>
                        </div>
                      ) : (
                        <p className="ai-preview">
                          {explanation.replace(/[#*_`>|\[\]]/g, ' ').replace(/\s+/g, ' ').slice(0, 240)}
                          {explanation.length > 240 ? '…' : ''}
                        </p>
                      )}
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        ) : (
          <Empty
            icon={ShieldCheck}
            title={currentStatus === 'Completed' ? 'No findings returned' : 'Findings not available yet'}
            description={
              currentStatus === 'Completed'
                ? 'The completed scan returned no matching findings.'
                : 'Findings will appear when the scan has completed and been processed.'
            }
          />
        )}
      </div>
    </div>
  );
}

function SettingsPage({ user, setUser, notify, logout }) {
  const [compact, setCompact] = useState(localStorage.getItem('ss_compact') === 'true');
  const [scanAlerts, setScanAlerts] = useState(localStorage.getItem('ss_scan_alerts') !== 'false');
  const [name, setName] = useState(user?.name || '');
  const [email, setEmail] = useState(user?.email || '');
  const [password, setPassword] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [busy, setBusy] = useState(false);

  const savePreferences = () => {
    localStorage.setItem('ss_compact', String(compact));
    localStorage.setItem('ss_scan_alerts', String(scanAlerts));
    document.documentElement.dataset.compact = String(compact);
    notify('Preferences saved on this device.');
  };

  const saveProfile = async e => {
    e.preventDefault();
    setBusy(true);
    try {
      const profile = await api.updateProfile({ name, email });
      setUser(profile);
      localStorage.setItem('securescan_user', JSON.stringify(profile));
      notify('Profile updated.');
    } catch (err) {
      notify(`Profile API unavailable: ${err.message}`, 'error');
    } finally {
      setBusy(false);
    }
  };

  const changePassword = async e => {
    e.preventDefault();
    setBusy(true);
    try {
      await api.changePassword({ currentPassword, newPassword: password });
      setPassword('');
      setCurrentPassword('');
      notify('Password updated.');
    } catch (err) {
      notify(`Password API unavailable: ${err.message}`, 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page-content">
      <PageHeading eyebrow="WORKSPACE" title="Settings" description="Manage account information and local workspace preferences." />
      <div className="settings-grid">
        <div className="panel settings-content">
          <h3>Profile</h3>
          <p>Profile changes require the profile endpoints documented in the backend guide.</p>
          <form onSubmit={saveProfile}>
            <label className="field-label">Full name</label>
            <input className="text-input" value={name} onChange={e => setName(e.target.value)} required />
            <label className="field-label">Email</label>
            <input className="text-input" type="email" value={email} onChange={e => setEmail(e.target.value)} required />
            <button className="btn primary" disabled={busy}>Save profile</button>
          </form>

          <hr />
          <h3>Change password</h3>
          <form onSubmit={changePassword}>
            <label className="field-label">Current password</label>
            <input className="text-input" type="password" value={currentPassword} onChange={e => setCurrentPassword(e.target.value)} required />
            <label className="field-label">New password</label>
            <input className="text-input" type="password" minLength="8" value={password} onChange={e => setPassword(e.target.value)} required />
            <button className="btn secondary" disabled={busy}>Update password</button>
          </form>
        </div>

        <div className="panel settings-content">
          <h3>Workspace preferences</h3>
          <p>These preferences are saved in this browser.</p>
          <label className="field-label">
            <input type="checkbox" checked={compact} onChange={e => setCompact(e.target.checked)} /> Compact layout
          </label>
          <label className="field-label">
            <input type="checkbox" checked={scanAlerts} onChange={e => setScanAlerts(e.target.checked)} /> Scan completion notifications
          </label>
          <button className="btn primary" onClick={savePreferences}>Save preferences</button>
          <hr />
          <h3>Session</h3>
          <p>Sign out from this device and clear the saved JWT.</p>
          <button className="btn secondary" onClick={logout}><LogOut size={15} /> Sign out</button>
        </div>
      </div>
    </div>
  );
}

function NotificationsPage({ items, clear }) {
  return (
    <div className="page-content">
      <PageHeading
        eyebrow="ACTIVITY"
        title="Notifications"
        description="Scan and workspace events from this browser session."
        actions={<button className="btn secondary" onClick={clear}>Clear notifications</button>}
      />
      <div className="panel">
        {items.length ? items.map(n => (
          <div className="integration-row" key={n.id}>
            <div className="repo-icon"><Bell size={16} /></div>
            <div><strong>{n.message}</strong><small>{dateLabel(n.at)}</small></div>
            <Badge type={n.type === 'error' ? 'danger' : 'success'}>{n.type}</Badge>
          </div>
        )) : (
          <Empty icon={Bell} title="You're all caught up" description="Scan events and action feedback will appear here during this session." />
        )}
      </div>
    </div>
  );
}

function AuthPage({ signup = false, onDone, notify }) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const navigate = useNavigate();

  const submit = async e => {
    e.preventDefault();
    setBusy(true);
    setError('');

    try {
      if (signup) {
        await api.signup({ name, email, password });
        notify('Account created. Sign in to continue.');
        navigate('/login');
      } else {
        await api.login({ email, password });
        onDone({ name: name || email.split('@')[0], email });
      }
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="auth-page">
      <form className="auth-card" onSubmit={submit}>
        <div className="brand auth-brand">
          <div className="brand-mark"><ShieldCheck size={22} /></div>
          <div><strong>SecureScan<span> AI</span></strong><small>SECURITY PLATFORM</small></div>
        </div>

        <h1>{signup ? 'Create your account' : 'Welcome back'}</h1>
        <p>{signup ? 'Start securing your code with AI-powered analysis.' : 'Sign in to your security workspace.'}</p>

        {signup && (
          <>
            <label className="field-label">Full name</label>
            <input className="text-input" value={name} onChange={e => setName(e.target.value)} required />
          </>
        )}

        <label className="field-label">Email address</label>
        <input
          className="text-input"
          type="email"
          value={email}
          onChange={e => setEmail(e.target.value)}
          required
          placeholder="you@company.com"
        />

        <label className="field-label">Password</label>
        <input
          className="text-input"
          type="password"
          value={password}
          onChange={e => setPassword(e.target.value)}
          minLength={signup ? 8 : 1}
          required
          placeholder="Enter your password"
        />

        {error && <p role="alert" className="form-error">{error}</p>}

        <button className="btn primary auth-submit" disabled={busy}>
          {busy ? 'Please wait…' : signup ? 'Create account' : 'Sign in'} <ArrowRight size={15} />
        </button>

        <div className="auth-switch">
          {signup ? 'Already have an account?' : 'New to SecureScan AI?'}{' '}
          <button
            type="button"
            className="text-action"
            onClick={() => navigate(signup ? '/login' : '/signup')}
          >
            {signup ? 'Sign in' : 'Create account'}
          </button>
        </div>
      </form>
    </div>
  );
}

export default App;
