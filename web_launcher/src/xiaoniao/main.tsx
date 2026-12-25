import {createRoot} from "react-dom/client";
import "./tokens.css";
import "../style.css";
import "../launcher-shell.css";
import "./glass.css";
import {XiaoNiaoShell} from "./XiaoNiaoShell";

createRoot(document.getElementById("root")!).render(<XiaoNiaoShell/>);
