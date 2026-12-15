import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import Layout from "./components/Layout.jsx";
import Login from "./pages/Login.jsx";
import Dashboard from "./pages/Dashboard.jsx";
import Payments from "./pages/Payments.jsx";
import FraudReview from "./pages/FraudReview.jsx";
import FraudDetail from "./pages/FraudDetail.jsx";
import Reconciliation from "./pages/Reconciliation.jsx";
import Notifications from "./pages/Notifications.jsx";
import Settings from "./pages/Settings.jsx";
import Audit from "./pages/Audit.jsx";
import { Skeleton } from "./components/ui.jsx";

export default function App() {
  const { user, loading, can } = useAuth();

  if (loading) return <div className="boot"><Skeleton h={14} w={160} /></div>;
  if (!user) return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  );

  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/dashboard" element={<Dashboard />} />
        <Route path="/payments" element={<Payments />} />
        <Route path="/fraud" element={<FraudReview />} />
        <Route path="/fraud/:id" element={<FraudDetail />} />
        <Route path="/reconciliation" element={<Reconciliation />} />
        <Route path="/notifications" element={<Notifications />} />
        <Route path="/settings" element={<Settings />} />
        <Route path="/audit" element={can("MERCHANT_ADMIN", "PLATFORM_ADMIN", "SUPPORT") ? <Audit /> : <Navigate to="/dashboard" replace />} />
        <Route path="*" element={<Navigate to="/dashboard" replace />} />
      </Route>
    </Routes>
  );
}
