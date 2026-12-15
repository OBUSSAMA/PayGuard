import React from "react";
import { createRoot } from "react-dom/client";
import { HashRouter } from "react-router-dom";
import App from "./App.jsx";
import { AuthProvider } from "./auth.jsx";
import { ToastProvider } from "./components/ui.jsx";
import "./styles.css";

// HashRouter keeps routes like /#/payments, so the Spring Boot server needs no special URL rules.
createRoot(document.getElementById("root")).render(
  <HashRouter>
    <ToastProvider>
      <AuthProvider>
        <App />
      </AuthProvider>
    </ToastProvider>
  </HashRouter>
);
