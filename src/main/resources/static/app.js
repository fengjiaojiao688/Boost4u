/**
 * Boost4u API Client — shared across all workspace pages
 */
const Boost4u = (() => {
  const BASE = "";
  function getSID() {
    let sid = localStorage.getItem("boost4u_sid");
    if (!sid) {
      sid = "sess_" + Math.random().toString(36).slice(2, 10);
      localStorage.setItem("boost4u_sid", sid);
    }
    return sid;
  }

  // ── Helpers ──
  async function post(path, body) {
    const resp = await fetch(BASE + path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ session_id: getSID(), ...body }),
    });
    if (!resp.ok) {
      const err = await resp.json().catch(() => ({ error: resp.statusText }));
      throw new Error(err.error || resp.statusText);
    }
    return resp;
  }

  async function postJSON(path, body) {
    const resp = await post(path, body);
    return resp.json();
  }

  // ── Session ──
  const API = {
    SID: getSID(),

    /** Save API key + brand config */
    async saveConfig(cfg) {
      return postJSON("/api/session", { ...cfg, session_id: this.SID });
    },

    /** Load config */
    async loadConfig() {
      const resp = await fetch(`/api/session?session_id=${this.SID}`);
      return resp.json();
    },

    /** Verify the saved DashScope key against the DeepSeek primary model */
    async testAi() {
      return postJSON("/api/ai/test", {});
    },

    // ═══ Content Studio ═══

    /** Step 3: Generate creative directions */
    async generateDirections(params) {
      return postJSON("/api/studio/directions", params);
    },

    /** Step 4: Generate title options */
    async generateTitles(params) {
      return postJSON("/api/studio/titles", params);
    },

    /** Step 5: Generate outline */
    async generateOutline(params) {
      return postJSON("/api/studio/outline", params);
    },

    /** Step 6: Stream body text — returns a ReadableStream of tokens */
    async streamBody(params) {
      const resp = await post("/api/studio/generate-body", params);
      return resp.body.getReader();
    },

    /** Export Word */
    async exportDocx(title, markdown) {
      return postJSON("/api/studio/export-docx", { title, markdown });
    },

    /** Export PDF */
    async exportPdf(title, markdown) {
      return postJSON("/api/studio/export-pdf", { title, markdown });
    },

    // ═══ Brand Intelligence ═══

    /** Generate search queries */
    async generateSearchQueries(params) {
      return postJSON("/api/brand/search-queries", params);
    },

    /** Run all searches */
    async runSearch(params) {
      return postJSON("/api/brand/run-search", params);
    },

    /** Analyze search results */
    async analyzeSearchResults(params) {
      return postJSON("/api/brand/analyze-results", params);
    },

    /** Generate mention tracking queries */
    async generateMentionQueries(params) {
      return postJSON("/api/brand/mention-queries", params);
    },

    /** Run mention tracking */
    async runMentionTracking(params) {
      return postJSON("/api/brand/mention-run", params);
    },

    /** Analyze mention tracking results */
    async analyzeMentionResults(params) {
      return postJSON("/api/brand/mention-analyze", params);
    },

    // ═══ Content Insight ═══

    /** Run full 5-stage pipeline */
    async runInsightPipeline(params) {
      return postJSON("/api/insight/analyze", params);
    },

    // ═══ Action Center ═══

    /** Classify channels */
    async classifyChannels(params) {
      return postJSON("/api/action/channels", params);
    },

    /** Run A/B debate */
    async runDebate(params) {
      return postJSON("/api/action/debate", params);
    },
  };

  // ── UI Helpers ──
  const UI = {
    /** Show loading state on a button */
    setLoading(btn, loading, text = "处理中...") {
      if (loading) {
        btn.dataset.origText = btn.textContent;
        btn.textContent = text;
        btn.disabled = true;
        btn.style.opacity = "0.7";
      } else {
        btn.textContent = btn.dataset.origText || btn.textContent;
        btn.disabled = false;
        btn.style.opacity = "1";
      }
    },

    /** Show a status message in an element */
    showStatus(el, msg, type = "info") {
      if (typeof el === "string") el = document.querySelector(el);
      if (!el) return;
      const colors = {
        info: "var(--accent-blue)",
        success: "var(--success)",
        error: "var(--error)",
        warning: "var(--warning)",
      };
      el.innerHTML = msg;
      el.style.color = colors[type] || colors.info;
      el.style.display = "block";
    },

    /** Render JSON data as a formatted HTML table */
    renderTable(container, data, columns) {
      if (typeof container === "string") container = document.querySelector(container);
      if (!container || !data || !data.length) {
        if (container) container.innerHTML = '<p style="color:var(--text-muted);font-size:0.85rem">暂无数据</p>';
        return;
      }
      const cols = columns || Object.keys(data[0]);
      let html = '<table style="width:100%;border-collapse:collapse;font-size:0.8rem">';
      html += "<thead><tr>";
      cols.forEach(c => {
        const label = (typeof c === 'object') ? c.label : c;
        html += `<th style="text-align:left;padding:8px 12px;border-bottom:2px solid var(--border-default);color:var(--text-secondary);font-weight:600">${label}</th>`;
      });
      html += "</tr></thead><tbody>";
      data.forEach((row, i) => {
        html += `<tr style="border-bottom:1px solid var(--border-subtle)">`;
        cols.forEach(c => {
          const key = (typeof c === 'object') ? c.key : c;
          const val = row[key] !== undefined ? String(row[key]) : "";
          html += `<td style="padding:8px 12px;color:var(--text-primary);max-width:300px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${val}</td>`;
        });
        html += "</tr>";
      });
      html += "</tbody></table>";
      container.innerHTML = html;
    },

    /** Render a simple chip/badge */
    renderChips(container, items, colorClass) {
      if (typeof container === "string") container = document.querySelector(container);
      if (!container) return;
      container.innerHTML = items.map(item =>
        `<span style="display:inline-block;background:rgba(217,119,87,0.08);color:var(--accent-warm);border-radius:6px;padding:3px 10px;font-size:0.73rem;font-weight:500;margin:3px">${item}</span>`
      ).join("");
    },

    /** Download a base64 file */
    downloadFile(b64, filename, mime) {
      const byteChars = atob(b64);
      const bytes = new Uint8Array(byteChars.length);
      for (let i = 0; i < byteChars.length; i++) bytes[i] = byteChars.charCodeAt(i);
      const blob = new Blob([bytes], { type: mime });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url; a.download = filename;
      document.body.appendChild(a); a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
    },
  };

  return { API, UI };
})();
