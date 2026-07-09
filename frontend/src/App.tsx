import { useEffect, useState } from "react";

function App() {
  const [status, setStatus] = useState("...");
  useEffect(() => {
    fetch("http://localhost:8080/health")
      .then((r) => r.json())
      .then((d) => setStatus(d.status))
      .catch(() => setStatus("fail"));
  }, []);
  return <div style={{ padding: 24 }}>backend: {status}</div>;
}
export default App;