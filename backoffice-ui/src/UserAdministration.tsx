import * as React from 'react';
import axios from 'axios';
import {
  Alert,
  Box,
  Button,
  Checkbox,
  FormControlLabel,
  Grid,
  Paper,
  Stack,
  Switch,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';

interface ManagedUser {
  username: string;
  role: string;
  department: string;
  active: boolean;
  mfaEnabled: boolean;
  failedLoginAttempts: number;
  lockedUntil: string | null;
  createdAt: string;
}

interface ManagedSession {
  id: string;
  username: string;
  createdAt: string;
  expiresAt: string;
  revokedAt: string | null;
  active: boolean;
}

interface UserAdministrationProps {
  token: string;
}

export default function UserAdministration({ token }: UserAdministrationProps) {
  const [users, setUsers] = React.useState<ManagedUser[]>([]);
  const [sessions, setSessions] = React.useState<ManagedSession[]>([]);
  const [loading, setLoading] = React.useState(true);
  const [savingUser, setSavingUser] = React.useState<string | null>(null);
  const [processingSession, setProcessingSession] = React.useState<string | null>(null);
  const [error, setError] = React.useState<string | null>(null);
  const [notice, setNotice] = React.useState<string | null>(null);
  const [username, setUsername] = React.useState('');
  const [password, setPassword] = React.useState('');
  const [role, setRole] = React.useState('BANK_TELLER');
  const [department, setDepartment] = React.useState('BRANCH');
  const [mfaEnabled, setMfaEnabled] = React.useState(false);

  const headers = React.useMemo(() => ({ Authorization: `Bearer ${token}` }), [token]);

  const refresh = React.useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [userResponse, sessionResponse] = await Promise.all([
        axios.get<ManagedUser[]>('/mock-idp/admin/users', { headers }),
        axios.get<ManagedSession[]>('/mock-idp/admin/sessions', { headers }),
      ]);
      setUsers(userResponse.data);
      setSessions(sessionResponse.data);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
        ? 'Administrator access is required to manage users and sessions.'
        : 'User and session data could not be loaded.');
    } finally {
      setLoading(false);
    }
  }, [headers]);

  React.useEffect(() => {
    void refresh();
  }, [refresh]);

  const updateDraft = (usernameToUpdate: string, updates: Partial<ManagedUser>) => {
    setUsers((current) => current.map((user) => user.username === usernameToUpdate
      ? { ...user, ...updates }
      : user));
  };

  const saveUser = async (user: ManagedUser) => {
    setSavingUser(user.username);
    setError(null);
    setNotice(null);
    try {
      const response = await axios.put<ManagedUser>(
        `/mock-idp/admin/users/${encodeURIComponent(user.username)}`,
        {
          role: user.role,
          department: user.department,
          active: user.active,
          mfaEnabled: user.mfaEnabled,
        },
        { headers },
      );
      updateDraft(user.username, response.data);
      setNotice(`Updated ${user.username}; their existing sessions were revoked.`);
      await refresh();
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'User update failed.'
        : 'User update failed.');
    } finally {
      setSavingUser(null);
    }
  };

  const createUser = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError(null);
    setNotice(null);
    try {
      await axios.post('/mock-idp/admin/users', {
        username,
        password,
        role,
        department,
        active: true,
        mfaEnabled,
      }, { headers });
      setUsername('');
      setPassword('');
      setNotice(`Created synthetic user ${username}.`);
      await refresh();
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'User creation failed.'
        : 'User creation failed.');
    }
  };

  const revokeSession = async (session: ManagedSession) => {
    setProcessingSession(session.id);
    setError(null);
    setNotice(null);
    try {
      await axios.patch(`/mock-idp/admin/sessions/${encodeURIComponent(session.id)}/revoke`, {}, { headers });
      setNotice(`Revoked session for ${session.username}.`);
      await refresh();
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'Session revocation failed.'
        : 'Session revocation failed.');
    } finally {
      setProcessingSession(null);
    }
  };

  if (loading) {
    return <Alert severity="info">Loading user and session records…</Alert>;
  }

  return (
    <Stack spacing={2.5}>
      <Stack direction="row" justifyContent="space-between" alignItems="center">
        <Box>
          <Typography variant="h5" component="h2" sx={{ mb: 0.4 }}>Identity management</Typography>
          <Typography variant="body2" color="text.secondary">
            Manage synthetic users, role assignments, account status, MFA, and active sessions.
          </Typography>
        </Box>
        <Button variant="outlined" startIcon={<RefreshIcon />} onClick={() => void refresh()}>Refresh</Button>
      </Stack>
      {error && <Alert severity="error">{error}</Alert>}
      {notice && <Alert severity="success">{notice}</Alert>}

      <Paper sx={{ p: 2 }}>
        <Typography variant="h6" component="h3" sx={{ mb: 1.5 }}>Create synthetic user</Typography>
        <Box component="form" onSubmit={createUser}>
          <Grid container spacing={1.5} alignItems="center">
            <Grid item xs={12} sm={6} md={2.5}>
              <TextField label="Username" fullWidth size="small" value={username} required onChange={(e) => setUsername(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={2.5}>
              <TextField label="Initial password" fullWidth size="small" type="password" value={password} required onChange={(e) => setPassword(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={2}>
              <TextField label="Role" fullWidth size="small" value={role} required onChange={(e) => setRole(e.target.value.toUpperCase())} />
            </Grid>
            <Grid item xs={12} sm={6} md={2}>
              <TextField label="Department" fullWidth size="small" value={department} required onChange={(e) => setDepartment(e.target.value.toUpperCase())} />
            </Grid>
            <Grid item xs={12} sm={6} md={1.5}>
              <FormControlLabel control={<Checkbox checked={mfaEnabled} onChange={(e) => setMfaEnabled(e.target.checked)} />} label="MFA" />
            </Grid>
            <Grid item xs={12} sm={6} md={1.5}>
              <Button type="submit" variant="contained" fullWidth>Create</Button>
            </Grid>
          </Grid>
        </Box>
      </Paper>

      <Paper sx={{ p: 1 }}>
        <Typography variant="h6" component="h3" sx={{ p: 1 }}>Users</Typography>
        <Table size="small" aria-label="Managed users">
          <TableHead>
            <TableRow>
              <TableCell>Username</TableCell>
              <TableCell>Role</TableCell>
              <TableCell>Department</TableCell>
              <TableCell>Active</TableCell>
              <TableCell>MFA</TableCell>
              <TableCell>Failed logins</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {users.map((user) => (
              <TableRow key={user.username}>
                <TableCell>{user.username}</TableCell>
                <TableCell>
                  <TextField size="small" value={user.role} onChange={(e) => updateDraft(user.username, { role: e.target.value.toUpperCase() })} />
                </TableCell>
                <TableCell>
                  <TextField size="small" value={user.department} onChange={(e) => updateDraft(user.username, { department: e.target.value.toUpperCase() })} />
                </TableCell>
                <TableCell>
                  <Switch checked={user.active} onChange={(e) => updateDraft(user.username, { active: e.target.checked })} inputProps={{ 'aria-label': `Active ${user.username}` }} />
                </TableCell>
                <TableCell>
                  <Switch checked={user.mfaEnabled} onChange={(e) => updateDraft(user.username, { mfaEnabled: e.target.checked })} inputProps={{ 'aria-label': `MFA ${user.username}` }} />
                </TableCell>
                <TableCell>{user.failedLoginAttempts}</TableCell>
                <TableCell>
                  <Button size="small" variant="outlined" onClick={() => void saveUser(user)} disabled={savingUser === user.username}>
                    {savingUser === user.username ? 'Saving…' : 'Save'}
                  </Button>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Paper>

      <Paper sx={{ p: 1 }}>
        <Typography variant="h6" component="h3" sx={{ p: 1 }}>Sessions</Typography>
        <Table size="small" aria-label="Managed sessions">
          <TableHead>
            <TableRow>
              <TableCell>User</TableCell>
              <TableCell>Created</TableCell>
              <TableCell>Expires</TableCell>
              <TableCell>Status</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {sessions.map((session) => (
              <TableRow key={session.id}>
                <TableCell>{session.username}</TableCell>
                <TableCell>{new Date(session.createdAt).toLocaleString()}</TableCell>
                <TableCell>{new Date(session.expiresAt).toLocaleString()}</TableCell>
                <TableCell>{session.active ? 'Active' : session.revokedAt ? 'Revoked' : 'Expired'}</TableCell>
                <TableCell>
                  {session.active && (
                    <Button size="small" color="error" onClick={() => void revokeSession(session)}
                      disabled={processingSession === session.id}>
                      {processingSession === session.id ? 'Revoking…' : 'Revoke'}
                    </Button>
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Paper>
    </Stack>
  );
}
