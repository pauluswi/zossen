import { lazy, Suspense, useState } from 'react'
import { Activity, BadgeCheck, Fingerprint, LogOut, ShieldCheck } from 'lucide-react'
import axios from 'axios'
import CssBaseline from '@mui/material/CssBaseline'
import { ThemeProvider, createTheme } from '@mui/material/styles'
import Button from '@mui/material/Button'
import Login from './Login'
import Approvals from './Approvals'
import AuditTrail from './AuditTrail'

const SecurityDashboard = lazy(() => import('./SecurityDashboard'))

interface LogEntry {
  msg: string;
  type: 'info' | 'success' | 'error' | 'warning';
  time: string;
}

const theme = createTheme({
  palette: {
    mode: 'light',
    primary: { main: '#176b5b', dark: '#105144', light: '#e8f4f0' },
    secondary: { main: '#294c46' },
    success: { main: '#25836d' },
    warning: { main: '#b7791f' },
    error: { main: '#bd4d4d' },
    background: { default: '#f5f7f6', paper: '#ffffff' },
    text: { primary: '#172b27', secondary: '#687873' },
    divider: '#e7ece9',
  },
  shape: { borderRadius: 12 },
  typography: {
    fontFamily: '"DM Sans", "Segoe UI", sans-serif',
    button: { fontWeight: 650, textTransform: 'none' },
    h5: { fontWeight: 700, letterSpacing: '-0.025em' },
    h6: { fontWeight: 650, letterSpacing: '-0.02em' },
  },
  components: {
    MuiPaper: {
      styleOverrides: {
        root: { border: '1px solid #e7ece9', boxShadow: '0 8px 26px rgba(30, 55, 48, 0.045)' },
      },
    },
    MuiButton: {
      styleOverrides: {
        root: { borderRadius: 9, paddingInline: 16 },
        contained: { boxShadow: 'none' },
      },
    },
    MuiTableCell: {
      styleOverrides: {
        head: { color: '#687873', fontSize: '0.72rem', fontWeight: 700, letterSpacing: '0.06em', textTransform: 'uppercase' },
        root: { borderColor: '#edf0ee' },
      },
    },
  },
})

const roleLabels: Record<string, string> = {
  alice: 'Teller',
  bob: 'Supervisor',
  charlie: 'Auditor',
  david: 'Administrator',
  eve: 'Fraud analyst',
}

function tokenHasAdministratorRole(token: string): boolean {
  try {
    const encodedClaims = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const paddedClaims = encodedClaims.padEnd(Math.ceil(encodedClaims.length / 4) * 4, '=')
    const claims = JSON.parse(atob(paddedClaims)) as { realm_access?: { roles?: string[] } }
    return claims.realm_access?.roles?.some((role) =>
      role === 'ROLE_ADMIN' || role === 'ROLE_BANK_ADMIN' || role === 'BANK_ADMIN') ?? false
  } catch {
    return false
  }
}

function App() {
  const [token, setToken] = useState<string | null>(null)
  const [currentUser, setCurrentUser] = useState<string | null>(null)
  const [logs, setLogs] = useState<LogEntry[]>([])
  const [showSecurityDashboard, setShowSecurityDashboard] = useState(false)
  const isAdministrator = currentUser === 'david' || (token !== null && tokenHasAdministratorRole(token))

  const addLog = (msg: string, type: LogEntry['type'] = 'info') => {
    setLogs(prev => [{ msg, type, time: new Date().toLocaleTimeString() }, ...prev])
  }

  const handleLoginSuccess = (newToken: string, username: string) => {
    setToken(newToken)
    setCurrentUser(username)
    setShowSecurityDashboard(username === 'david' || tokenHasAdministratorRole(newToken))
    setLogs([{ msg: `Secure session started for ${username}.`, type: 'success', time: new Date().toLocaleTimeString() }])
  }

  const handleLogout = async () => {
    if (token) {
      try {
        await axios.post('/mock-idp/logout', {}, {
          headers: { Authorization: `Bearer ${token}` }
        })
      } catch {
        addLog('Session could not be revoked by the server.', 'error')
      }
    }
    setToken(null)
    setCurrentUser(null)
    setShowSecurityDashboard(false)
    setLogs([])
  }

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      {!token ? (
        <Login onLoginSuccess={handleLoginSuccess} />
      ) : (
        <div className="workspace">
          <header className="topbar">
            <a className="brand" href="/" aria-label="Zossen home">
              <span className="brand-mark"><ShieldCheck size={21} strokeWidth={2.2} /></span>
              <span className="brand-name">zossen<span> / operations</span></span>
            </a>
            <div className="topbar-right">
              {isAdministrator && (
                <Button
                  variant={showSecurityDashboard ? 'contained' : 'outlined'}
                  size="small"
                  onClick={() => setShowSecurityDashboard((visible) => !visible)}
                >
                  {showSecurityDashboard ? 'Approvals' : 'Security dashboard'}
                </Button>
              )}
              <span className="environment-badge"><span className="status-dot" /> Local demo</span>
              <span className="topbar-divider" />
              <div className="user-summary">
                <span className="user-avatar">{currentUser?.slice(0, 1).toUpperCase()}</span>
                <span className="user-label"><strong>{currentUser}</strong><small>{roleLabels[currentUser ?? ''] ?? 'Team member'}</small></span>
              </div>
              <button className="logout-button" onClick={handleLogout} aria-label="Sign out">
                <LogOut size={17} /><span>Sign out</span>
              </button>
            </div>
          </header>

          <main className="workspace-content">
            <div className="workspace-heading">
              <div>
                <div className="eyebrow"><span className="eyebrow-line" /> ZERO-TRUST BACKOFFICE</div>
                <h1>{showSecurityDashboard ? 'Security operations' : currentUser === 'charlie' ? 'Audit & oversight' : 'Transaction approvals'}</h1>
                <p>{showSecurityDashboard
                  ? 'Monitor policy decisions, sessions, authentication failures, and certificate health.'
                  : 'Review sensitive activity with identity, policy, and audit controls in one place.'}</p>
              </div>
              <div className="secure-session"><BadgeCheck size={17} /><span>Secure session active</span></div>
            </div>

            <section className="trust-strip" aria-label="Security status">
              <div className="trust-item">
                <span className="trust-icon"><Fingerprint size={19} /></span>
                <span><small>Identity</small><strong>Verified</strong></span>
              </div>
              <span className="trust-separator" />
              <div className="trust-item">
                <span className="trust-icon"><ShieldCheck size={19} /></span>
                <span><small>Access policy</small><strong>Enforced per request</strong></span>
              </div>
              <span className="trust-separator" />
              <div className="trust-item">
                <span className="trust-icon"><Activity size={19} /></span>
                <span><small>Token signing</small><strong>RS256 · 15 min</strong></span>
              </div>
            </section>

            <div className="workspace-grid">
              <section className="primary-workspace">
                {showSecurityDashboard ? (
                  <Suspense fallback={<div>Loading security operations…</div>}>
                    <SecurityDashboard token={token} />
                  </Suspense>
                ) : currentUser === 'charlie' ? (
                  <AuditTrail token={token} />
                ) : (
                  <Approvals
                    token={token}
                    currentUser={currentUser || 'unknown'}
                    onLog={addLog}
                  />
                )}
              </section>

              <aside className="activity-panel">
                <div className="activity-heading">
                  <div>
                    <div className="eyebrow">THIS SESSION</div>
                    <h2>Activity</h2>
                  </div>
                  <span className="activity-icon"><Activity size={17} /></span>
                </div>
                <p className="activity-description">Actions from your current workspace appear here.</p>
                <div className="activity-list" aria-live="polite">
                  {logs.length === 0 ? (
                    <div className="activity-empty">
                      <span className="empty-icon"><Activity size={20} /></span>
                      <strong>No activity yet</strong>
                      <span>Updates will appear as you work.</span>
                    </div>
                  ) : logs.map((log, index) => (
                    <div className="activity-entry" key={`${log.time}-${index}`}>
                      <span className={`activity-marker activity-marker-${log.type}`} />
                      <div className="activity-copy">
                        <span>{log.msg}</span>
                        <time>{log.time}</time>
                      </div>
                    </div>
                  ))}
                </div>
                <div className="activity-footnote"><span className="status-dot" /> Activity is local to this session</div>
              </aside>
            </div>
            <footer className="workspace-footer">
              <span>© Zossen · Security showcase</span>
              <span>Mock environment — no real banking systems connected</span>
            </footer>
          </main>
        </div>
      )}
    </ThemeProvider>
  )
}

export default App
