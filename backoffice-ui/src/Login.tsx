import * as React from 'react';
import { ArrowRight, BadgeCheck, Fingerprint, LockKeyhole, ShieldCheck } from 'lucide-react';
import {
  Alert,
  Box,
  Button,
  FormControl,
  InputLabel,
  MenuItem,
  Paper,
  Select,
  TextField,
  Typography,
} from '@mui/material';
import axios from 'axios';

interface LoginProps {
  onLoginSuccess: (token: string, username: string) => void;
}

const demoUsers = [
  { username: 'alice', label: 'Alice', detail: 'Teller · Branch' },
  { username: 'bob', label: 'Bob', detail: 'Supervisor · Operations · MFA' },
  { username: 'charlie', label: 'Charlie', detail: 'Auditor · Compliance' },
  { username: 'david', label: 'David', detail: 'Administrator · IT Security · MFA' },
  { username: 'eve', label: 'Eve', detail: 'Fraud analyst · Risk' },
];

export default function Login({ onLoginSuccess }: LoginProps) {
  const [username, setUsername] = React.useState('bob');
  const [password, setPassword] = React.useState('DemoPass123!');
  const [challengeId, setChallengeId] = React.useState<string | null>(null);
  const [demoOtp, setDemoOtp] = React.useState<string | null>(null);
  const [codeVerifier, setCodeVerifier] = React.useState<string | null>(null);
  const [authState, setAuthState] = React.useState<string | null>(null);
  const [otp, setOtp] = React.useState('');
  const [error, setError] = React.useState<string | null>(null);
  const [loading, setLoading] = React.useState(false);

  const base64Url = (bytes: Uint8Array) =>
    btoa(String.fromCharCode(...bytes))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '');

  const randomValue = () => base64Url(crypto.getRandomValues(new Uint8Array(32)));

  const exchangeCode = async (code: string, verifier: string) => {
    const response = await axios.post('/oauth2/token', {
      grant_type: 'authorization_code',
      client_id: 'zossen-ui',
      redirect_uri: `${window.location.origin}/auth/callback`,
      code,
      code_verifier: verifier
    });
    onLoginSuccess(response.data.access_token, username);
  };

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setLoading(true);
    setError(null);

    try {
      if (challengeId) {
        const response = await axios.post('/oauth2/authorize/mfa', {
          challenge_id: challengeId,
          otp
        });
        if (!codeVerifier || !authState || !response.data.code || response.data.state !== authState) {
          setError('Authorization code flow could not be completed.');
          return;
        }
        setChallengeId(null);
        setDemoOtp(null);
        setCodeVerifier(null);
        setAuthState(null);
        await exchangeCode(response.data.code, codeVerifier);
      } else {
        const verifier = randomValue();
        const challenge = base64Url(new Uint8Array(await crypto.subtle.digest(
          'SHA-256',
          new TextEncoder().encode(verifier)
        )));
        const state = randomValue();
        const response = await axios.post('/oauth2/authorize', {
          response_type: 'code',
          client_id: 'zossen-ui',
          redirect_uri: `${window.location.origin}/auth/callback`,
          scope: 'openid profile email accounts:read transfers:read transfers:create transfers:approve',
          state,
          nonce: randomValue(),
          code_challenge: challenge,
          code_challenge_method: 'S256',
          username,
          password
        });
        if (response.data.status === 'MFA_REQUIRED') {
          setCodeVerifier(verifier);
          setAuthState(state);
          setChallengeId(response.data.challenge_id);
          setDemoOtp(response.data.demo_otp);
        } else {
          if (response.data.state !== state) {
            setError('Authorization state validation failed.');
            return;
          }
          if (!response.data.code) {
            setError('The identity provider did not return an authorization code.');
            return;
          }
          await exchangeCode(response.data.code, verifier);
        }
      }
    } catch (err) {
      console.error('Login failed');
      setError(axios.isAxiosError(err)
        ? err.response?.data?.detail || 'Authentication failed. Check your credentials and try again.'
        : 'Authentication failed.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="login-screen">
      <aside className="login-aside">
        <a className="login-brand" href="/" aria-label="Zossen home">
          <span className="login-brand-mark"><ShieldCheck size={22} /></span>
          <span>zossen</span>
        </a>
        <div className="login-aside-content">
          <div className="login-overline"><span /> TRUST, BUILT INTO EVERY ACTION</div>
          <h1>Banking operations,<br /><em>without blind spots.</em></h1>
          <p>A local security showcase for identity-aware transaction approvals and tamper-evident audit.</p>
          <div className="login-assurance-list">
            <div><span className="assurance-icon"><Fingerprint size={18} /></span><span><strong>Verify every identity</strong><small>OIDC authorization code + PKCE</small></span></div>
            <div><span className="assurance-icon"><LockKeyhole size={18} /></span><span><strong>Protect every session</strong><small>Short-lived, RS256-signed access</small></span></div>
            <div><span className="assurance-icon"><BadgeCheck size={18} /></span><span><strong>Prove every decision</strong><small>Policy checks and audit events</small></span></div>
          </div>
        </div>
        <div className="login-aside-footer"><span className="status-dot" /> Local mock environment <span className="aside-footer-divider">·</span> No external platforms</div>
      </aside>

      <section className="login-main">
        <div className="login-main-top"><span>SECURE BACKOFFICE</span><span className="login-top-indicator"><span className="status-dot" /> Demo environment</span></div>
        <Paper className="login-card" elevation={0}>
          <div className="login-card-icon"><LockKeyhole size={21} /></div>
          <Typography className="login-card-kicker">WELCOME BACK</Typography>
          <Typography component="h2" className="login-card-title">Sign in to your workspace</Typography>
          <Typography className="login-card-description">
            Choose a synthetic identity to explore role-based access.
          </Typography>

          <Box component="form" onSubmit={handleSubmit} className="login-form">
            <FormControl fullWidth>
              <InputLabel id="user-select-label">Demo identity</InputLabel>
              <Select
                labelId="user-select-label"
                id="user-select"
                value={username}
                label="Demo identity"
                disabled={Boolean(challengeId) || loading}
                onChange={(event) => setUsername(event.target.value)}
              >
                {demoUsers.map(user => (
                  <MenuItem key={user.username} value={user.username}>
                    <span className="demo-user-option"><strong>{user.label}</strong><small>{user.detail}</small></span>
                  </MenuItem>
                ))}
              </Select>
            </FormControl>

            <TextField
              fullWidth
              name="password"
              label="Demo password"
              type="password"
              id="password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              disabled={Boolean(challengeId) || loading}
              autoComplete="current-password"
              required
            />

            {challengeId && (
              <div className="mfa-panel">
                <div className="mfa-heading"><span className="mfa-icon"><Fingerprint size={18} /></span><span><strong>Additional verification</strong><small>Enter the simulated one-time code.</small></span></div>
                <TextField
                  fullWidth
                  label="One-time code"
                  value={otp}
                  onChange={(event) => setOtp(event.target.value.replace(/\D/g, '').slice(0, 6))}
                  inputProps={{ inputMode: 'numeric', maxLength: 6, 'aria-label': 'One-time code' }}
                  autoComplete="one-time-code"
                  required
                  autoFocus
                />
                <div className="demo-otp-note">Demo OTP <strong>{demoOtp}</strong></div>
              </div>
            )}

            {error && <Alert severity="error" role="alert">{error}</Alert>}

            <Button
              type="submit"
              fullWidth
              variant="contained"
              size="large"
              disabled={loading || (Boolean(challengeId) && otp.length !== 6)}
              endIcon={!loading && <ArrowRight size={17} />}
              className="login-submit"
            >
              {loading ? 'Verifying securely…' : challengeId ? 'Verify and continue' : 'Continue securely'}
            </Button>
          </Box>
          <div className="login-card-footer"><LockKeyhole size={13} /> Credentials stay in this local demo</div>
        </Paper>
        <div className="login-main-footer">Protected by local identity and policy controls <span>·</span> Zossen security showcase</div>
      </section>
    </main>
  );
}
