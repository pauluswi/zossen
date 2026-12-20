# 🏦 Backoffice UI

This directory contains the frontend application for the Zossen project, a modern web interface built with React and Vite, styled with Material UI to simulate a professional banking operations portal.

## 🚀 Technology Stack

- **Framework**: React
- **Build Tool**: Vite
- **UI Components**: Material UI
- **Styling**: TailwindCSS (for layout and custom styling)
- **API Communication**: Axios
- **Language**: TypeScript

## ⚙️ Running the Application

**Prerequisites:**
- Node.js and npm installed.
- The Zossen Spring Boot backend must be running on `localhost:8080`.

1.  **Navigate to the directory:**
    ```sh
    cd backoffice-ui
    ```

2.  **Install dependencies:**
    ```sh
    npm install
    ```

3.  **Start the development server:**
    ```sh
    npm run dev
    ```

4.  **Open your browser** and navigate to `http://localhost:5173` (or the URL provided by Vite).

## 🌊 User Flow for Showcase

This mock-first journey demonstrates separation of duties: a **Supervisor** approves a transaction, an **Auditor** verifies the audit record, and an **Administrator** reviews security operations. All identities and banking data are synthetic; no external platform is used.

### 1. Sign in as Supervisor

Choose **Bob — Supervisor / Operations**, enter the demo password `DemoPass123!`, and provide the one-time code displayed by the local mock identity provider.

![Current login screen](../screenshots/ui-journey/01-login.png)

![Local mock MFA challenge](../screenshots/ui-journey/02-mfa.png)

### 2. Approve a transaction

Review the pending items and approve one using the green checkmark. The transaction is removed from the queue and a success notification appears. Sign out when finished.

![Supervisor approvals](../screenshots/ui-journey/03-supervisor-approvals.png)

![Approval recorded](../screenshots/ui-journey/04-approval-recorded.png)

### 3. Verify as Auditor

Sign in as **Charlie — Auditor / Compliance**. Find the supervisor’s `EXECUTE_APPROVAL` event in the audit trail and open it to inspect its cryptographic proof.

![Auditor audit trail](../screenshots/ui-journey/05-auditor-audit-trail.png)

![Audit event and hash-chain proof](../screenshots/ui-journey/06-audit-event-proof.png)

### 4. Review security operations

Sign in as **David — Administrator** and complete the local mock MFA challenge to review policy, session, authentication, certificate, and high-risk-event metrics.

![Administrator security operations overview](../screenshots/ui-journey/07-security-overview.png)

Open **Simulation lab** and run **High-risk transfer without MFA**. The result is `STEP_UP` (`HTTP 428`): policy requires additional authentication before approval.

![Security simulation requiring step-up authentication](../screenshots/ui-journey/08-step-up-simulation.png)

The images in `screenshots/` outside `screenshots/ui-journey/` are retained as historical captures; they show an earlier UI and are not part of this walkthrough.
