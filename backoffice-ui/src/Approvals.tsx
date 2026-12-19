import * as React from 'react';
import Box from '@mui/material/Box';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import TableSortLabel from '@mui/material/TableSortLabel';
import Paper from '@mui/material/Paper';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import Chip from '@mui/material/Chip';
import Stack from '@mui/material/Stack';
import IconButton from '@mui/material/IconButton';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import CancelIcon from '@mui/icons-material/Cancel';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import TextField from '@mui/material/TextField';
import Snackbar from '@mui/material/Snackbar';
import Alert from '@mui/material/Alert';
import Grid from '@mui/material/Grid';
import FormControl from '@mui/material/FormControl';
import InputLabel from '@mui/material/InputLabel';
import Select from '@mui/material/Select';
import MenuItem from '@mui/material/MenuItem';
import Checkbox from '@mui/material/Checkbox';
import Toolbar from '@mui/material/Toolbar';
import Tooltip from '@mui/material/Tooltip';
import TablePagination from '@mui/material/TablePagination';
import Drawer from '@mui/material/Drawer';
import Divider from '@mui/material/Divider';
import { alpha } from '@mui/material/styles';
import { visuallyHidden } from '@mui/utils';
import axios from 'axios';

interface Approval extends Data {
  makerComment: string;
}

interface TransferResponse {
  id: string;
  type: string;
  amount: number;
  createdBy: string;
  createdAt: string;
  description: string;
}

function toApproval(transfer: TransferResponse): Approval {
  return {
    id: transfer.id,
    ref: transfer.id,
    type: transfer.type,
    amount: transfer.amount,
    createdBy: transfer.createdBy,
    date: new Date(transfer.createdAt).toLocaleString(),
    makerComment: transfer.description,
  };
}

// Sorting Types
type Order = 'asc' | 'desc';
interface Data {
  id: string;
  ref: string;
  type: string;
  amount: number;
  createdBy: string;
  date: string;
}

// Comparator Functions
function descendingComparator<T>(a: T, b: T, orderBy: keyof T) {
  if (b[orderBy] < a[orderBy]) {
    return -1;
  }
  if (b[orderBy] > a[orderBy]) {
    return 1;
  }
  return 0;
}

function getComparator<Key extends keyof any>(
  order: Order,
  orderBy: Key,
): (a: { [key in Key]: number | string }, b: { [key in Key]: number | string }) => number {
  return order === 'desc'
    ? (a, b) => descendingComparator(a, b, orderBy)
    : (a, b) => -descendingComparator(a, b, orderBy);
}

// Head Cells Configuration
interface HeadCell {
  id: keyof Data;
  label: string;
  numeric: boolean;
}

const headCells: readonly HeadCell[] = [
  { id: 'ref', label: 'Reference No', numeric: false },
  { id: 'type', label: 'Type', numeric: false },
  { id: 'amount', label: 'Amount', numeric: true },
  { id: 'createdBy', label: 'Created By', numeric: false },
  { id: 'date', label: 'Date', numeric: false },
];

interface ApprovalsProps {
  token: string;
  currentUser: string;
  onLog: (msg: string, type: 'info' | 'success' | 'error' | 'warning') => void;
}

export default function Approvals({ token, onLog }: ApprovalsProps) {
  const [approvals, setApprovals] = React.useState<Approval[]>([]);
  const [selected, setSelected] = React.useState<readonly string[]>([]);
  const [loading, setLoading] = React.useState(true);
  const [loadError, setLoadError] = React.useState(false);
  const onLogRef = React.useRef(onLog);

  React.useEffect(() => {
    onLogRef.current = onLog;
  }, [onLog]);

  React.useEffect(() => {
    let active = true;
    setLoading(true);
    setLoadError(false);
    axios.get<TransferResponse[]>('/api/transfers', {
      headers: { Authorization: `Bearer ${token}` },
    }).then(({ data }) => {
      if (active) {
        setApprovals(data.map(toApproval));
      }
    }).catch(() => {
      if (active) {
        setLoadError(true);
        onLogRef.current('Could not load pending transfers from the banking API.', 'error');
      }
    }).finally(() => {
      if (active) setLoading(false);
    });
    return () => { active = false; };
  }, [token]);

  const [rejectDialogOpen, setRejectDialogOpen] = React.useState(false);
  const [rejectReason, setRejectReason] = React.useState('');
  const [snackbarOpen, setSnackbarOpen] = React.useState(false);
  const [snackbarMessage, setSnackbarMessage] = React.useState('');
  const [snackbarSeverity, setSnackbarSeverity] = React.useState<'success' | 'error'>('success');

  // Drawer State
  const [drawerOpen, setDrawerOpen] = React.useState(false);
  const [selectedApproval, setSelectedApproval] = React.useState<Approval | null>(null);

  // Filters
  const [refNo, setRefNo] = React.useState('');
  const [type, setType] = React.useState('ALL');
  const [startDate, setStartDate] = React.useState('');
  const [endDate, setEndDate] = React.useState('');

  // Pagination & Sorting
  const [page, setPage] = React.useState(0);
  const [rowsPerPage, setRowsPerPage] = React.useState(5);
  const [order, setOrder] = React.useState<Order>('desc');
  const [orderBy, setOrderBy] = React.useState<keyof Data>('date');

  // Filter Logic
  const filteredApprovals = approvals.filter((item) => {
    const approvalDate = item.date.slice(0, 10);
    return (type === 'ALL' || item.type === type) &&
      (!refNo || item.ref.includes(refNo)) &&
      (!startDate || approvalDate >= startDate) &&
      (!endDate || approvalDate <= endDate);
  });

  // Sorting Logic
  const sortedApprovals = React.useMemo(() => {
     return filteredApprovals.sort(getComparator(order, orderBy));
  }, [filteredApprovals, order, orderBy]);

  // Pagination Logic
  const paginatedApprovals = sortedApprovals.slice(
    page * rowsPerPage,
    page * rowsPerPage + rowsPerPage
  );

  // Selection Logic
  const handleSelectAllClick = (event: React.ChangeEvent<HTMLInputElement>) => {
    if (event.target.checked) {
      const newSelected = filteredApprovals.map((n) => n.id);
      setSelected(newSelected);
      return;
    }
    setSelected([]);
  };

  const handleCheckboxClick = (_event: React.MouseEvent<unknown>, id: string) => {
    const selectedIndex = selected.indexOf(id);
    let newSelected: readonly string[] = [];

    if (selectedIndex === -1) {
      newSelected = newSelected.concat(selected, id);
    } else if (selectedIndex === 0) {
      newSelected = newSelected.concat(selected.slice(1));
    } else if (selectedIndex === selected.length - 1) {
      newSelected = newSelected.concat(selected.slice(0, -1));
    } else if (selectedIndex > 0) {
      newSelected = newSelected.concat(
        selected.slice(0, selectedIndex),
        selected.slice(selectedIndex + 1),
      );
    }
    setSelected(newSelected);
  };

  const handleRowClick = (row: Approval) => {
      setSelectedApproval(row);
      setDrawerOpen(true);
  };

  const isSelected = (id: string) => selected.indexOf(id) !== -1;

  // --- API Actions ---

  const callApproveApi = async (transactionId: string) => {
    try {
      onLog(`Approving transaction ${transactionId}...`, 'info');
      await axios.post(
        `/api/transfers/${encodeURIComponent(transactionId)}/approve`,
        {},
        { headers: { Authorization: `Bearer ${token}` } }
      );
      onLog(`✅ Transaction ${transactionId} approved.`, 'success');
      return true;
    } catch (error: unknown) {
      if (axios.isAxiosError(error)) {
        const status = error.response?.status;
        const decision = error.response?.data?.decision;
        const reason = error.response?.data?.reason;
        if (decision === 'STEP_UP' || status === 428) {
          onLog(`Additional MFA is required to approve ${transactionId}. Sign in with an MFA-enabled identity.`, 'warning');
        } else if (decision === 'DENY') {
          const reasonLabel = reason === 'SEGREGATION_OF_DUTIES_VIOLATION'
            ? 'Self-approval is not permitted'
            : reason === 'DEPARTMENT_MISMATCH'
              ? 'Your department does not match this transfer'
              : reason === 'SCOPE_NOT_GRANTED'
                ? 'Your token is missing the transfer approval permission'
                : reason === 'RESOURCE_NOT_FOUND'
                  ? 'Transfer was not found in the mock catalog'
                  : 'Your role is not permitted to approve transfers';
          onLog(`${reasonLabel} for ${transactionId} [${reason ?? 'POLICY_DENIED'}].`, 'error');
        } else {
          onLog(`Approval request failed for ${transactionId} (HTTP ${status ?? 'unknown'}).`, 'error');
        }
      } else {
        onLog(`Approval request failed for ${transactionId}.`, 'error');
      }
      return false;
    }
  };

  const handleBulkApprove = async () => {
    const itemsToApprove = approvals.filter(item => selected.includes(item.id));
    let successCount = 0;

    for (const item of itemsToApprove) {
      const success = await callApproveApi(item.id);
      if (success) {
        successCount++;
        // Remove from list locally on success
        setApprovals(prev => prev.filter(p => p.id !== item.id));
      }
    }

    if (successCount > 0) {
      setSnackbarMessage(`${successCount} transactions approved successfully.`);
      setSnackbarSeverity('success');
      setSnackbarOpen(true);
    } else {
      setSnackbarMessage(`Failed to approve selected transactions.`);
      setSnackbarSeverity('error');
      setSnackbarOpen(true);
    }
    setSelected([]);
  };

  const handleSingleApprove = async (id: string, ref: string) => {
    const success = await callApproveApi(id);
    if (success) {
      setApprovals(prev => prev.filter(item => item.id !== id));
      setSnackbarMessage(`Transaction ${ref} approved successfully.`);
      setSnackbarSeverity('success');
      setSnackbarOpen(true);
    } else {
      setSnackbarMessage(`Failed to approve transaction ${ref}.`);
      setSnackbarSeverity('error');
      setSnackbarOpen(true);
    }
  };

  const handleBulkRejectOpen = () => {
    setRejectDialogOpen(true);
  };

  const handleBulkReject = async () => {
    let successCount = 0;
    for (const id of selected) {
      try {
        await axios.post(`/api/transfers/${encodeURIComponent(id)}/reject`, { reason: rejectReason.trim() }, {
          headers: { Authorization: `Bearer ${token}` },
        });
        successCount++;
        setApprovals((current) => current.filter((item) => item.id !== id));
      } catch {
        onLog(`Could not reject transfer ${id}.`, 'error');
      }
    }
    setSnackbarMessage(`${successCount} of ${selected.length} transfers rejected.`);
    setSnackbarSeverity(successCount > 0 ? 'success' : 'error');
    setSnackbarOpen(true);
    setRejectDialogOpen(false);
    setRejectReason('');
    setSelected([]);
  };

  const handleSingleRejectOpen = (id: string) => {
      setSelected([id]);
      setRejectDialogOpen(true);
  };

  const handleCloseRejectDialog = () => {
    setRejectDialogOpen(false);
    setRejectReason('');
  };

  // --- Sorting & Pagination ---

  const handleRequestSort = (property: keyof Data) => {
    const isAsc = orderBy === property && order === 'asc';
    setOrder(isAsc ? 'desc' : 'asc');
    setOrderBy(property);
  };

  const handleChangePage = (_event: unknown, newPage: number) => {
    setPage(newPage);
  };

  const handleChangeRowsPerPage = (event: React.ChangeEvent<HTMLInputElement>) => {
    setRowsPerPage(parseInt(event.target.value, 10));
    setPage(0);
  };

  return (
    <Box sx={{ width: '100%' }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} spacing={1} mb={2}>
        <Box>
          <Typography variant="h5" component="h2" gutterBottom sx={{ mb: 0.4 }}>
            Pending approvals
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Review and decide on high-impact transaction requests.
          </Typography>
        </Box>
        <Chip
          label={`${filteredApprovals.length} awaiting review`}
          size="small"
          sx={{ color: '#176b5b', bgcolor: '#edf7f2', fontWeight: 650 }}
        />
      </Stack>

      {/* Filters */}
      <Paper sx={{ p: 2, mb: 2 }}>
        <Grid container spacing={2} alignItems="center">
            <Grid item xs={12} md={3}>
                <TextField
                label="Reference No"
                fullWidth
                value={refNo}
                onChange={(e) => {
                    setRefNo(e.target.value);
                    setPage(0);
                }}
                placeholder="e.g. 025093"
                size="small"
                />
            </Grid>
            <Grid item xs={12} md={2}>
                <TextField
                label="Start Date"
                type="date"
                fullWidth
                size="small"
                value={startDate}
                onChange={(e) => {
                    setStartDate(e.target.value);
                    setPage(0);
                }}
                InputLabelProps={{ shrink: true }}
                />
            </Grid>
            <Grid item xs={12} md={2}>
                <TextField
                label="End Date"
                type="date"
                fullWidth
                size="small"
                value={endDate}
                onChange={(e) => {
                    setEndDate(e.target.value);
                    setPage(0);
                }}
                InputLabelProps={{ shrink: true }}
                />
            </Grid>
            <Grid item xs={12} md={3}>
                <FormControl fullWidth>
                <InputLabel id="approval-type-label">Type</InputLabel>
                <Select
                    labelId="approval-type-label"
                    value={type}
                    label="Type"
                    size="small"
                    onChange={(e) => {
                        setType(e.target.value as string);
                        setPage(0);
                    }}
                >
                    <MenuItem value="ALL">All</MenuItem>
                    <MenuItem value="ADJUSTMENT">Adjustment</MenuItem>
                    <MenuItem value="REVERSAL">Reversal</MenuItem>
                    <MenuItem value="REFUND">Refund</MenuItem>
                    <MenuItem value="RECON_WRITE_OFF">Recon Write Off</MenuItem>
                    <MenuItem value="FEE_OVERRIDE">Fee Override</MenuItem>
                    <MenuItem value="LIMIT_OVERRIDE">Limit Override</MenuItem>
                    <MenuItem value="TRANSFER">Transfer</MenuItem>
                </Select>
                </FormControl>
            </Grid>
        </Grid>
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1.5 }}>
          Filters apply as you type. Select a row to inspect its request details.
        </Typography>
      </Paper>

      {/* Bulk Action Toolbar */}
      {selected.length > 0 && (
        <Toolbar
          sx={{
            pl: { sm: 2 },
            pr: { xs: 1, sm: 1 },
            bgcolor: (theme) => alpha(theme.palette.primary.main, 0.1),
            mb: 1,
            borderRadius: 1
          }}
        >
          <Typography
            sx={{ flex: '1 1 100%' }}
            color="inherit"
            variant="subtitle1"
            component="div"
          >
            {selected.length} selected
          </Typography>

          <Stack direction="row" spacing={1}>
            <Tooltip title="Approve Selected">
                <Button
                    variant="contained"
                    color="success"
                    startIcon={<CheckCircleIcon />}
                    onClick={handleBulkApprove}
                >
                    Approve
                </Button>
            </Tooltip>
            <Tooltip title="Reject Selected">
                <Button
                    variant="contained"
                    color="error"
                    startIcon={<CancelIcon />}
                    onClick={handleBulkRejectOpen}
                >
                    Reject
                </Button>
            </Tooltip>
          </Stack>
        </Toolbar>
      )}

      {loading ? (
          <Alert severity="info">Loading pending transfers…</Alert>
      ) : loadError ? (
          <Alert severity="error">Pending transfers could not be loaded. Check your session and try signing in again.</Alert>
      ) : paginatedApprovals.length === 0 ? (
          <Alert severity="info">No pending approvals found matching criteria.</Alert>
      ) : (
        <Paper>
            <TableContainer>
                <Table sx={{ minWidth: 650 }} aria-label="approvals table">
                <TableHead>
                    <TableRow>
                    <TableCell padding="checkbox">
                        <Checkbox
                            inputProps={{ 'aria-label': 'Select all filtered approvals' }}
                            color="primary"
                            indeterminate={selected.length > 0 && selected.length < filteredApprovals.length}
                            checked={filteredApprovals.length > 0 && selected.length === filteredApprovals.length}
                            onChange={handleSelectAllClick}
                        />
                    </TableCell>
                    {headCells.map((headCell) => (
                        <TableCell
                            key={headCell.id}
                            align={headCell.numeric ? 'right' : 'left'}
                            sortDirection={orderBy === headCell.id ? order : false}
                        >
                            <TableSortLabel
                                active={orderBy === headCell.id}
                                direction={orderBy === headCell.id ? order : 'asc'}
                                onClick={() => handleRequestSort(headCell.id)}
                            >
                                {headCell.label}
                                {orderBy === headCell.id ? (
                                <Box component="span" sx={visuallyHidden}>
                                    {order === 'desc' ? 'sorted descending' : 'sorted ascending'}
                                </Box>
                                ) : null}
                            </TableSortLabel>
                        </TableCell>
                    ))}
                    <TableCell align="center">Action</TableCell>
                    </TableRow>
                </TableHead>
                <TableBody>
                    {paginatedApprovals.map((row) => {
                        const isItemSelected = isSelected(row.id);
                        return (
                            <TableRow
                                key={row.id}
                                hover
                                role="checkbox"
                                aria-checked={isItemSelected}
                                selected={isItemSelected}
                                sx={{ cursor: 'pointer' }}
                            >
                                <TableCell padding="checkbox" onClick={(event) => handleCheckboxClick(event, row.id)}>
                                    <Checkbox
                                        inputProps={{ 'aria-label': `Select ${row.ref}` }}
                                        color="primary"
                                        checked={isItemSelected}
                                    />
                                </TableCell>
                                <TableCell component="th" scope="row" sx={{ fontFamily: 'monospace' }} onClick={() => handleRowClick(row)}>
                                {row.ref}
                                </TableCell>
                                <TableCell onClick={() => handleRowClick(row)}>
                                    <Chip label={row.type.replace(/_/g, ' ')} size="small" />
                                </TableCell>
                                <TableCell align="right" onClick={() => handleRowClick(row)}>€{row.amount.toFixed(2)}</TableCell>
                                <TableCell onClick={() => handleRowClick(row)}>{row.createdBy}</TableCell>
                                <TableCell onClick={() => handleRowClick(row)}>{row.date}</TableCell>
                                <TableCell align="center">
                                    <Stack direction="row" spacing={1} justifyContent="center">
                                        <IconButton
                                            color="success"
                                            size="small"
                                            aria-label={`Approve ${row.ref}`}
                                            onClick={(e) => {
                                              e.stopPropagation();
                                              handleSingleApprove(row.id, row.ref);
                                            }}
                                        >
                                            <CheckCircleIcon />
                                        </IconButton>
                                        <IconButton
                                            color="error"
                                            size="small"
                                            aria-label={`Reject ${row.ref}`}
                                            onClick={(e) => {
                                              e.stopPropagation();
                                              handleSingleRejectOpen(row.id);
                                            }}
                                        >
                                            <CancelIcon />
                                        </IconButton>
                                    </Stack>
                                </TableCell>
                            </TableRow>
                        );
                    })}
                </TableBody>
                </Table>
            </TableContainer>
            <TablePagination
                rowsPerPageOptions={[5, 10, 25]}
                component="div"
                count={filteredApprovals.length}
                rowsPerPage={rowsPerPage}
                page={page}
                onPageChange={handleChangePage}
                onRowsPerPageChange={handleChangeRowsPerPage}
            />
        </Paper>
      )}

      {/* Reject Dialog */}
      <Dialog open={rejectDialogOpen} onClose={handleCloseRejectDialog}>
        <DialogTitle>Reject Transaction(s)</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Please provide a reason for rejecting {selected.length > 0 ? `${selected.length} transactions` : 'this transaction'}.
          </DialogContentText>
          <TextField
            autoFocus
            margin="dense"
            id="reason"
            label="Rejection Reason"
            type="text"
            fullWidth
            variant="standard"
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
          />
        </DialogContent>
        <DialogActions>
          <Button onClick={handleCloseRejectDialog}>Cancel</Button>
          <Button onClick={handleBulkReject} color="error" disabled={!rejectReason.trim()}>
            Reject
          </Button>
        </DialogActions>
      </Dialog>

      {/* Snackbar Notification */}
      <Snackbar
        open={snackbarOpen}
        autoHideDuration={4000}
        onClose={() => setSnackbarOpen(false)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'right' }}
      >
        <Alert onClose={() => setSnackbarOpen(false)} severity={snackbarSeverity} sx={{ width: '100%' }}>
          {snackbarMessage}
        </Alert>
      </Snackbar>

      {/* Detail Drawer */}
      <Drawer
        anchor="right"
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
      >
        <Box sx={{ width: 400, p: 3 }}>
          <Typography variant="h5" gutterBottom>
            Approval Details
          </Typography>
          <Divider sx={{ mb: 2 }} />

          {selectedApproval && (
            <Stack spacing={2}>
              <Box>
                <Typography variant="caption" color="text.secondary">Reference No</Typography>
                <Typography variant="body1" sx={{ fontFamily: 'monospace' }}>{selectedApproval.ref}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">Date</Typography>
                <Typography variant="body1">{selectedApproval.date}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">Type</Typography>
                <Box>
                    <Chip label={selectedApproval.type.replace(/_/g, ' ')} />
                </Box>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">Amount</Typography>
                <Typography variant="h6">€{selectedApproval.amount.toFixed(2)}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">Created By</Typography>
                <Typography variant="body1">{selectedApproval.createdBy}</Typography>
              </Box>

              <Divider />

              <Box>
                <Typography variant="caption" color="text.secondary">Maker Comment</Typography>
                <Paper variant="outlined" sx={{ p: 1, bgcolor: '#f5f5f5' }}>
                    <Typography variant="body2">{selectedApproval.makerComment}</Typography>
                </Paper>
              </Box>
            </Stack>
          )}
        </Box>
      </Drawer>
    </Box>
  );
}
