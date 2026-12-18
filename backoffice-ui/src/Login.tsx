import * as React from 'react';
import Avatar from '@mui/material/Avatar';
import Button from '@mui/material/Button';
import CssBaseline from '@mui/material/CssBaseline';
import TextField from '@mui/material/TextField';
import Box from '@mui/material/Box';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import Typography from '@mui/material/Typography';
import Container from '@mui/material/Container';
import { createTheme, ThemeProvider } from '@mui/material/styles';
import MenuItem from '@mui/material/MenuItem';
import Select from '@mui/material/Select';
import InputLabel from '@mui/material/InputLabel';
import FormControl from '@mui/material/FormControl';
import axios from 'axios';

const theme = createTheme();

interface LoginProps {
  onLoginSuccess: (token: string, username: string) => void;
}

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
          throw new Error('Authorization code flow could not be completed.');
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
          scope: 'openid profile email',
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
            throw new Error('Authorization state validation failed.');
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
    <ThemeProvider theme={theme}>
      <Container component="main" maxWidth="xs">
        <CssBaseline />
        <Box
          sx={{
            marginTop: 8,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
          }}
        >
          <Avatar sx={{ m: 1, bgcolor: 'secondary.main' }}>
            <LockOutlinedIcon />
          </Avatar>
          <Typography component="h1" variant="h5">
            Backoffice Banking Operations
          </Typography>
          <Box component="form" onSubmit={handleSubmit} noValidate sx={{ mt: 1, width: '100%' }}>

            <FormControl fullWidth margin="normal">
              <InputLabel id="user-select-label">Demo User</InputLabel>
              <Select
                labelId="user-select-label"
                id="user-select"
                value={username}
                label="Demo User"
                disabled={Boolean(challengeId)}
                onChange={(e) => setUsername(e.target.value as string)}
              >
                <MenuItem value="alice">Alice — Teller / Branch</MenuItem>
                <MenuItem value="bob">Bob — Supervisor / Operations (MFA)</MenuItem>
                <MenuItem value="charlie">Charlie — Auditor / Compliance</MenuItem>
                <MenuItem value="david">David — Admin / IT Security (MFA)</MenuItem>
                <MenuItem value="eve">Eve — Fraud Analyst / Risk</MenuItem>
              </Select>
            </FormControl>

            <TextField
              margin="normal"
              fullWidth
              name="password"
              label="Demo password"
              type="password"
              id="password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              disabled={Boolean(challengeId)}
              required
            />

            {challengeId && (
              <>
                <TextField
                  margin="normal"
                  fullWidth
                  label="One-time code"
                  value={otp}
                  onChange={(event) => setOtp(event.target.value)}
                  inputProps={{ inputMode: 'numeric', maxLength: 6 }}
                  required
                />
                <Typography color="text.secondary" variant="body2">
                  Local demo OTP: {demoOtp}
                </Typography>
              </>
            )}

            {error && (
              <Typography color="error" variant="body2" sx={{ mt: 1 }}>
                {error}
              </Typography>
            )}

            <Button
              type="submit"
              fullWidth
              variant="contained"
              disabled={loading}
              sx={{ mt: 3, mb: 2 }}
            >
              {loading ? 'Verifying...' : challengeId ? 'Verify OTP' : 'Sign In with OIDC'}
            </Button>
          </Box>
        </Box>
      </Container>
    </ThemeProvider>
  );
}
