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

interface PolicyConfiguration {
  policyName: string;
  active: boolean;
  mfaThreshold: number | null;
  description: string;
  updatedAt: string;
}

interface PolicyDecision {
  decision: 'ALLOW' | 'DENY' | 'STEP_UP';
  subject: string;
  resource: string;
  reason: string;
  policy: string;
}

interface DecisionHistoryEntry {
  id: string;
  timestamp: string;
  actor: string;
  action: string;
  resourceId: string;
  result: string;
  details: string;
}

interface PolicyAdministrationProps {
  token: string;
}

export default function PolicyAdministration({ token }: PolicyAdministrationProps) {
  const [policies, setPolicies] = React.useState<PolicyConfiguration[]>([]);
  const [history, setHistory] = React.useState<DecisionHistoryEntry[]>([]);
  const [loading, setLoading] = React.useState(true);
  const [savingPolicy, setSavingPolicy] = React.useState<string | null>(null);
  const [error, setError] = React.useState<string | null>(null);
  const [notice, setNotice] = React.useState<string | null>(null);
  const [decision, setDecision] = React.useState<PolicyDecision | null>(null);
  const [subject, setSubject] = React.useState('branch-supervisor');
  const [role, setRole] = React.useState('ROLE_BANK_SUPERVISOR');
  const [department, setDepartment] = React.useState('BRANCH');
  const [resourceOwner, setResourceOwner] = React.useState('alice');
  const [resourceDepartment, setResourceDepartment] = React.useState('BRANCH');
  const [amount, setAmount] = React.useState('1500');
  const [risk, setRisk] = React.useState('LOW');
  const [mfaAuthenticated, setMfaAuthenticated] = React.useState(false);

  const headers = React.useMemo(() => ({ Authorization: `Bearer ${token}` }), [token]);

  const loadData = React.useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [policyResponse, historyResponse] = await Promise.all([
        axios.get<PolicyConfiguration[]>('/security-operations/admin/policies', { headers }),
        axios.get<DecisionHistoryEntry[]>('/security-operations/admin/policies/decisions', { headers }),
      ]);
      setPolicies(policyResponse.data);
      setHistory(historyResponse.data);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
        ? 'Administrator access is required to manage policies.'
        : 'Policy settings and decision history could not be loaded.');
    } finally {
      setLoading(false);
    }
  }, [headers]);

  React.useEffect(() => {
    void loadData();
  }, [loadData]);

  const updateDraft = (policyName: string, updates: Partial<PolicyConfiguration>) => {
    setPolicies((current) => current.map((policy) => policy.policyName === policyName
      ? { ...policy, ...updates }
      : policy));
  };

  const savePolicy = async (policy: PolicyConfiguration) => {
    setSavingPolicy(policy.policyName);
    setError(null);
    setNotice(null);
    try {
      const response = await axios.put<PolicyConfiguration>(
        `/security-operations/admin/policies/${encodeURIComponent(policy.policyName)}`,
        { active: policy.active, mfaThreshold: policy.mfaThreshold },
        { headers },
      );
      updateDraft(policy.policyName, response.data);
      setNotice(`${policy.policyName} saved.`);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'Policy update was rejected.'
        : 'Policy update failed.');
    } finally {
      setSavingPolicy(null);
    }
  };

  const simulate = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setDecision(null);
    setError(null);
    setNotice(null);
    try {
      const response = await axios.post<PolicyDecision>(
        '/security-operations/admin/policies/simulate',
        {
          subject,
          roles: [role],
          scopes: ['transfers:approve'],
          subjectDepartment: department,
          resourceOwner,
          resourceDepartment,
          amount: Number(amount),
          risk,
          mfaAuthenticated,
        },
        { headers },
      );
      setDecision(response.data);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.detail ?? 'Policy simulation failed.'
        : 'Policy simulation failed.');
      return;
    }

    try {
      const historyResponse = await axios.get<DecisionHistoryEntry[]>(
        '/security-operations/admin/policies/decisions',
        { headers },
      );
      setHistory(historyResponse.data);
    } catch {
      setNotice('Simulation completed, but decision history could not be refreshed.');
    }
  };

  if (loading) {
    return <Alert severity="info">Loading policy configuration…</Alert>;
  }

  return (
    <Stack spacing={2.5}>
      <Box>
        <Typography variant="h5" component="h2" sx={{ mb: 0.4 }}>Policy administration</Typography>
        <Typography variant="body2" color="text.secondary">
          Policy updates take effect immediately in this local runtime. Disabled policies fail closed.
        </Typography>
      </Box>
      {error && <Alert severity="error">{error}</Alert>}
      {notice && <Alert severity="success">{notice}</Alert>}

      <Grid container spacing={1.5}>
        {policies.map((policy) => (
          <Grid item xs={12} key={policy.policyName}>
            <Paper sx={{ p: 2 }}>
              <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ xs: 'stretch', sm: 'center' }} spacing={2}>
                <Box sx={{ flex: 1 }}>
                  <Typography variant="subtitle1" fontWeight={700}>{policy.policyName}</Typography>
                  <Typography variant="body2" color="text.secondary">{policy.description}</Typography>
                </Box>
                <Stack direction="row" alignItems="center" spacing={1}>
                  {policy.mfaThreshold !== null && (
                    <TextField
                      size="small"
                      type="number"
                      label="MFA threshold (€)"
                      value={policy.mfaThreshold}
                      inputProps={{ min: 1, max: 1000000000, step: 100 }}
                      onChange={(event) => updateDraft(policy.policyName, {
                        mfaThreshold: event.target.value === '' ? null : Number(event.target.value),
                      })}
                      sx={{ width: 170 }}
                    />
                  )}
                  <FormControlLabel
                    control={
                      <Switch
                        checked={policy.active}
                        onChange={(event) => updateDraft(policy.policyName, { active: event.target.checked })}
                      />
                    }
                    label={policy.active ? 'Active' : 'Disabled'}
                  />
                  <Button
                    variant="contained"
                    onClick={() => void savePolicy(policy)}
                    disabled={savingPolicy === policy.policyName}
                  >
                    {savingPolicy === policy.policyName ? 'Saving…' : 'Save'}
                  </Button>
                </Stack>
              </Stack>
            </Paper>
          </Grid>
        ))}
      </Grid>

      <Paper sx={{ p: 2 }}>
        <Typography variant="h6" component="h3" sx={{ mb: 0.5 }}>Simulate transfer approval</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          Evaluate a synthetic request against the same active policy used by the banking gateway.
        </Typography>
        <Box component="form" onSubmit={simulate}>
          <Grid container spacing={1.5}>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Subject" fullWidth size="small" value={subject} onChange={(e) => setSubject(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Role" fullWidth size="small" value={role} onChange={(e) => setRole(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Department" fullWidth size="small" value={department} onChange={(e) => setDepartment(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Resource owner" fullWidth size="small" value={resourceOwner} onChange={(e) => setResourceOwner(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Resource department" fullWidth size="small" value={resourceDepartment} onChange={(e) => setResourceDepartment(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Amount (€)" fullWidth size="small" type="number" value={amount} onChange={(e) => setAmount(e.target.value)} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <TextField label="Risk level" fullWidth size="small" value={risk} onChange={(e) => setRisk(e.target.value.toUpperCase())} />
            </Grid>
            <Grid item xs={12} sm={6} md={3}>
              <FormControlLabel
                control={<Checkbox checked={mfaAuthenticated} onChange={(e) => setMfaAuthenticated(e.target.checked)} />}
                label="MFA authenticated"
              />
            </Grid>
            <Grid item xs={12}>
              <Button type="submit" variant="contained">Run simulation</Button>
            </Grid>
          </Grid>
        </Box>
        {decision && (
          <Alert severity={decision.decision === 'ALLOW' ? 'success' : decision.decision === 'STEP_UP' ? 'warning' : 'error'} sx={{ mt: 2 }}>
            {decision.decision}: {decision.reason} · {decision.policy}
          </Alert>
        )}
      </Paper>

      <Paper sx={{ p: 2 }}>
        <Typography variant="h6" component="h3" sx={{ mb: 1 }}>Recent policy decisions</Typography>
        {history.length === 0 ? (
          <Typography variant="body2" color="text.secondary">No policy decisions have been recorded.</Typography>
        ) : (
          <Table size="small" aria-label="Recent policy decisions">
            <TableHead>
              <TableRow>
                <TableCell>Time</TableCell>
                <TableCell>Actor</TableCell>
                <TableCell>Result</TableCell>
                <TableCell>Resource</TableCell>
                <TableCell>Decision details</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {history.slice(0, 10).map((entry) => (
                <TableRow key={entry.id}>
                  <TableCell>{new Date(entry.timestamp).toLocaleString()}</TableCell>
                  <TableCell>{entry.actor}</TableCell>
                  <TableCell>{entry.result}</TableCell>
                  <TableCell sx={{ fontFamily: 'monospace' }}>{entry.resourceId}</TableCell>
                  <TableCell>{entry.details}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </Paper>
    </Stack>
  );
}
