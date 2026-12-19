import * as React from 'react';
import axios from 'axios';
import {
  Alert,
  Box,
  Button,
  Chip,
  Grid,
  Paper,
  Stack,
  Typography,
} from '@mui/material';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';

interface Scenario {
  id: string;
  category: string;
  description: string;
  selectedIdentity: string;
  requestedOperation: string;
  expectedOutcome: string;
}

interface SimulationResult {
  scenarioId: string;
  selectedIdentity: string;
  requestedOperation: string;
  authenticationOutcome: string;
  authorizationOutcome: string;
  policyOutcome: string;
  finalResult: string;
  transportOutcome: string;
  auditEventId: string;
  correlationId: string | null;
  explanation: string;
  executedAt: string;
}

interface SecuritySimulationLabProps {
  token: string;
}

export default function SecuritySimulationLab({ token }: SecuritySimulationLabProps) {
  const [scenarios, setScenarios] = React.useState<Scenario[]>([]);
  const [results, setResults] = React.useState<Record<string, SimulationResult>>({});
  const [loading, setLoading] = React.useState(true);
  const [runningId, setRunningId] = React.useState<string | null>(null);
  const [error, setError] = React.useState<string | null>(null);

  React.useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    axios.get<Scenario[]>('/security-operations/admin/simulations', {
      headers: { Authorization: `Bearer ${token}` },
    }).then(({ data }) => {
      if (active) setScenarios(data);
    }).catch((requestError: unknown) => {
      if (active) {
        setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
          ? 'Administrator access is required to run security simulations.'
          : 'Simulation scenarios could not be loaded.');
      }
    }).finally(() => {
      if (active) setLoading(false);
    });
    return () => { active = false; };
  }, [token]);

  const runScenario = async (scenarioId: string) => {
    setRunningId(scenarioId);
    setError(null);
    try {
      const { data } = await axios.post<SimulationResult>(
        `/security-operations/admin/simulations/${encodeURIComponent(scenarioId)}/run`,
        {},
        { headers: { Authorization: `Bearer ${token}` } },
      );
      setResults((current) => ({ ...current, [scenarioId]: data }));
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
        ? 'Administrator access is required to run security simulations.'
        : 'The simulation could not be completed. Check the backend logs and try again.');
    } finally {
      setRunningId(null);
    }
  };

  return (
    <Box>
      <Typography variant="h6" component="h3" sx={{ mb: 0.5 }}>Security simulation lab</Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        Run fixed scenarios against the local authentication, authorization, JWT, and mTLS controls.
        No external systems or user-supplied targets are contacted.
      </Typography>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {loading ? (
        <Alert severity="info">Loading local scenarios…</Alert>
      ) : (
        <Grid container spacing={1.5}>
          {scenarios.map((scenario) => {
            const result = results[scenario.id];
            const resultColor = result?.finalResult === 'ALLOW'
              ? 'success'
              : result?.finalResult === 'STEP_UP' ? 'warning' : 'error';
            return (
              <Grid item xs={12} md={6} key={scenario.id}>
                <Paper variant="outlined" sx={{ p: 2, height: '100%' }}>
                  <Stack direction="row" justifyContent="space-between" alignItems="flex-start" spacing={1}>
                    <Box>
                      <Typography variant="overline" color="text.secondary">{scenario.category}</Typography>
                      <Typography variant="subtitle1" fontWeight={700}>{scenario.description}</Typography>
                    </Box>
                    <Button
                      size="small"
                      variant="outlined"
                      startIcon={<PlayArrowIcon />}
                      disabled={runningId !== null}
                      onClick={() => void runScenario(scenario.id)}
                    >
                      {runningId === scenario.id ? 'Running…' : 'Run'}
                    </Button>
                  </Stack>
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                    <strong>{scenario.selectedIdentity}</strong> · {scenario.requestedOperation}
                  </Typography>
                  <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
                    Expected: {scenario.expectedOutcome}
                  </Typography>
                  {result && (
                    <Box sx={{ mt: 2, pt: 1.5, borderTop: 1, borderColor: 'divider' }}>
                      <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                        <Chip size="small" color={resultColor} label={result.finalResult} />
                        <Typography variant="caption">{result.transportOutcome}</Typography>
                      </Stack>
                      <Typography variant="body2">{result.explanation}</Typography>
                      <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
                        Authentication: {result.authenticationOutcome} · Authorization: {result.authorizationOutcome}
                        {' · '}Policy: {result.policyOutcome}
                      </Typography>
                      <Typography variant="caption" color="text.secondary" display="block">
                        Audit event: {result.auditEventId} · Correlation: {result.correlationId ?? '—'}
                      </Typography>
                      <Typography variant="caption" color="text.secondary" display="block">
                        {new Date(result.executedAt).toLocaleString()}
                      </Typography>
                    </Box>
                  )}
                </Paper>
              </Grid>
            );
          })}
        </Grid>
      )}
    </Box>
  );
}
