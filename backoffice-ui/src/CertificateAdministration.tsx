import * as React from 'react';
import axios from 'axios';
import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';

interface ManagedCertificate {
  serviceName: string;
  serialNumber: string;
  generation: number;
  issuedAt: string;
  expiresAt: string;
  status: 'ACTIVE' | 'EXPIRED' | 'REVOKED' | 'SUPERSEDED';
  reason: string | null;
}

interface CertificateAdministrationProps {
  token: string;
}

const serviceIdentities = ['payment-service', 'account-service', 'fraud-service', 'audit-service'];

export default function CertificateAdministration({ token }: CertificateAdministrationProps) {
  const [certificates, setCertificates] = React.useState<ManagedCertificate[]>([]);
  const [loading, setLoading] = React.useState(true);
  const [workingService, setWorkingService] = React.useState<string | null>(null);
  const [revokingSerial, setRevokingSerial] = React.useState<string | null>(null);
  const [revokeReason, setRevokeReason] = React.useState('');
  const [validityDays, setValidityDays] = React.useState('365');
  const [error, setError] = React.useState<string | null>(null);
  const [notice, setNotice] = React.useState<string | null>(null);

  const headers = React.useMemo(() => ({ Authorization: `Bearer ${token}` }), [token]);

  const refresh = React.useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await axios.get<ManagedCertificate[]>(
        '/service-identity/admin/certificates',
        { headers },
      );
      setCertificates(response.data);
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError) && requestError.response?.status === 403
        ? 'Administrator access is required to manage service certificates.'
        : 'Certificate registry could not be loaded.');
    } finally {
      setLoading(false);
    }
  }, [headers]);

  React.useEffect(() => {
    void refresh();
  }, [refresh]);

  const issueOrRotate = async (serviceName: string, rotate: boolean) => {
    setWorkingService(serviceName);
    setError(null);
    setNotice(null);
    try {
      const endpoint = `/service-identity/admin/certificates/${encodeURIComponent(serviceName)}${rotate ? '/rotate' : ''}`;
      await axios.post(endpoint, { validityDays: Number(validityDays) }, { headers });
      setNotice(`${serviceName} certificate ${rotate ? 'rotated' : 'issued'}.`);
      await refresh();
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'Certificate operation failed.'
        : 'Certificate operation failed.');
    } finally {
      setWorkingService(null);
    }
  };

  const revokeCertificate = async () => {
    if (!revokingSerial) return;
    setError(null);
    setNotice(null);
    try {
      await axios.post(
        `/service-identity/admin/certificates/${encodeURIComponent(revokingSerial)}/revoke`,
        { reason: revokeReason.trim() },
        { headers },
      );
      setNotice(`Certificate ${revokingSerial} revoked.`);
      setRevokingSerial(null);
      setRevokeReason('');
      await refresh();
    } catch (requestError: unknown) {
      setError(axios.isAxiosError(requestError)
        ? requestError.response?.data?.message ?? 'Certificate revocation failed.'
        : 'Certificate revocation failed.');
    }
  };

  if (loading) {
    return <Alert severity="info">Loading service certificate registry…</Alert>;
  }

  return (
    <Stack spacing={2.5}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} spacing={1}>
        <Box>
          <Typography variant="h5" component="h2" sx={{ mb: 0.4 }}>Certificate management</Typography>
          <Typography variant="body2" color="text.secondary">
            Issue, rotate, and revoke local service certificates. Rotation supersedes the previous certificate.
          </Typography>
        </Box>
        <Button variant="outlined" startIcon={<RefreshIcon />} onClick={() => void refresh()}>Refresh</Button>
      </Stack>
      {error && <Alert severity="error">{error}</Alert>}
      {notice && <Alert severity="success">{notice}</Alert>}

      <Paper sx={{ p: 2 }}>
        <Typography variant="subtitle1" fontWeight={700} sx={{ mb: 1 }}>Certificate validity</Typography>
        <Stack direction="row" spacing={1} alignItems="center">
          <TextField
            type="number"
            size="small"
            label="Validity (days)"
            value={validityDays}
            onChange={(event) => setValidityDays(event.target.value)}
            inputProps={{ min: 1, max: 3650 }}
            sx={{ width: 180 }}
          />
          <Typography variant="body2" color="text.secondary">Choose an identity below to issue or rotate.</Typography>
        </Stack>
      </Paper>

      <Paper sx={{ p: 1 }}>
        <Table size="small" aria-label="Service certificates">
          <TableHead>
            <TableRow>
              <TableCell>Service identity</TableCell>
              <TableCell>Serial</TableCell>
              <TableCell>Generation</TableCell>
              <TableCell>Expires</TableCell>
              <TableCell>Status</TableCell>
              <TableCell>Action</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {certificates.map((certificate) => {
              const managedService = serviceIdentities.includes(certificate.serviceName);
              const hasActiveCertificate = certificates.some((item) =>
                item.serviceName === certificate.serviceName && item.status === 'ACTIVE');
              return (
                <TableRow key={certificate.serialNumber}>
                  <TableCell>{certificate.serviceName}</TableCell>
                  <TableCell sx={{ fontFamily: 'monospace' }}>{certificate.serialNumber}</TableCell>
                  <TableCell>{certificate.generation}</TableCell>
                  <TableCell>{new Date(certificate.expiresAt).toLocaleDateString()}</TableCell>
                  <TableCell>{certificate.status}</TableCell>
                  <TableCell>
                    {managedService && certificate.status === 'ACTIVE' && (
                      <Stack direction="row" spacing={1}>
                        <Button size="small" onClick={() => void issueOrRotate(certificate.serviceName, true)}
                          disabled={workingService === certificate.serviceName}>
                          {workingService === certificate.serviceName ? 'Working…' : 'Rotate'}
                        </Button>
                        <Button size="small" color="error" onClick={() => setRevokingSerial(certificate.serialNumber)}>
                          Revoke
                        </Button>
                      </Stack>
                    )}
                    {managedService && certificate.status !== 'ACTIVE' && !hasActiveCertificate && (
                      <Button size="small" onClick={() => void issueOrRotate(certificate.serviceName, false)}
                        disabled={workingService === certificate.serviceName}>
                        {workingService === certificate.serviceName ? 'Working…' : 'Issue'}
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </Paper>

      <Dialog open={revokingSerial !== null} onClose={() => setRevokingSerial(null)}>
        <DialogTitle>Revoke service certificate</DialogTitle>
        <DialogContent>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            Revocation takes effect on the next TLS handshake for this certificate.
          </Typography>
          <TextField
            autoFocus
            fullWidth
            label="Reason"
            value={revokeReason}
            onChange={(event) => setRevokeReason(event.target.value)}
          />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setRevokingSerial(null)}>Cancel</Button>
          <Button color="error" onClick={() => void revokeCertificate()} disabled={!revokeReason.trim()}>
            Revoke certificate
          </Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
