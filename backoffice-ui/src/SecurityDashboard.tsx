import * as React from 'react';
import axios from 'axios';
import { Alert, Box, Button, Grid, Paper, Stack, Typography } from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';
import ShieldOutlinedIcon from '@mui/icons-material/ShieldOutlined';

interface DashboardMetrics {
  totalRequests: number;
  authorizedRequests: number;
  deniedRequests: number;
  activeSessions: number;
  failedAuthenticationAttempts: number;
  activeCertificates: number;
  expiredCertificates: number;
  highRiskEvents: number;
  generatedAt: string;
}

interface SecurityDashboardProps {
  token: string;
}

const metricCards: Array<{ key: keyof DashboardMetrics; label: string; tone: string }> = [
  { key: 'totalRequests', label: 'Policy-checked requests', tone: '#176b5b' },
  { key: 'authorizedRequests', label: 'Authorized', tone: '#25836d' },
  { key: 'deniedRequests', label: 'Denied', tone: '#bd4d4d' },
  { key: 'activeSessions', label: 'Active sessions', tone: '#4762a8' },
  { key: 'failedAuthenticationAttempts', label: 'Failed authentications', tone: '#b7791f' },
  { key: 'activeCertificates', label: 'Active certificates', tone: '#25836d' },
  { key: 'expiredCertificates', label: 'Expired certificates', tone: '#bd4d4d' },
  { key: 'highRiskEvents', label: 'High-risk events', tone: '#a44a53' },
];

export default function SecurityDashboard({ token }: SecurityDashboardProps) {
  const [metrics, setMetrics] = React.useState<DashboardMetrics | null>(null);
  const [loading, setLoading] = React.useState(true);
  const [error, setError] = React.useState<string | null>(null);

  const refresh = React.useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await axios.get<DashboardMetrics>('/security-operations/admin/dashboard', {
        headers: { Authorization: `Bearer ${token}` },
      });
      setMetrics(response.data);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
        ? 'Administrator access is required to view security operations.'
        : 'Security metrics could not be loaded. Try refreshing the dashboard.');
    } finally {
      setLoading(false);
    }
  }, [token]);

  React.useEffect(() => {
    void refresh();
  }, [refresh]);

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" mb={2}>
        <Box>
          <Typography variant="h5" component="h2" sx={{ mb: 0.4 }}>Security operations</Typography>
          <Typography variant="body2" color="text.secondary">
            Live identity, access, certificate, and risk indicators from the local environment.
          </Typography>
        </Box>
        <Button variant="outlined" startIcon={<RefreshIcon />} onClick={() => void refresh()} disabled={loading}>
          {loading ? 'Refreshing…' : 'Refresh'}
        </Button>
      </Stack>

      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {loading && !metrics ? (
        <Alert severity="info">Loading security metrics…</Alert>
      ) : metrics && (
        <>
          <Grid container spacing={1.5}>
            {metricCards.map((card) => (
              <Grid item xs={12} sm={6} md={3} key={card.key}>
                <Paper sx={{ p: 2.2, height: '100%' }}>
                  <Stack direction="row" justifyContent="space-between" alignItems="flex-start" spacing={1}>
                    <Box>
                      <Typography variant="body2" color="text.secondary" sx={{ minHeight: 40 }}>
                        {card.label}
                      </Typography>
                      <Typography variant="h4" sx={{ mt: 1, color: card.tone, fontWeight: 750 }}>
                        {metrics[card.key]}
                      </Typography>
                    </Box>
                    <ShieldOutlinedIcon sx={{ color: card.tone, opacity: 0.75 }} />
                  </Stack>
                </Paper>
              </Grid>
            ))}
          </Grid>
          <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 2 }}>
            Updated {new Date(metrics.generatedAt).toLocaleString()}. Request totals count gateway policy decisions.
          </Typography>
        </>
      )}
    </Box>
  );
}
