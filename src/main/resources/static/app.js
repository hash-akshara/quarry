// Quarry search page. All server text is inserted with textContent, never innerHTML,
// so titles and abstracts cannot inject markup.
(() => {
  "use strict";

  const form = document.getElementById("search-form");
  const input = document.getElementById("q");
  const statusEl = document.getElementById("status");
  const resultsEl = document.getElementById("results");

  /** Appends text to parent, wrapping each [start, end) span in <mark>. */
  function appendHighlighted(parent, text, spans) {
    let pos = 0;
    for (const { start, end } of spans) {
      if (start < pos || end > text.length) continue; // ignore malformed spans
      parent.appendChild(document.createTextNode(text.slice(pos, start)));
      const mark = document.createElement("mark");
      mark.textContent = text.slice(start, end);
      parent.appendChild(mark);
      pos = end;
    }
    parent.appendChild(document.createTextNode(text.slice(pos)));
  }

  function setStatus(text, isError = false) {
    statusEl.textContent = text;
    statusEl.classList.toggle("error", isError);
  }

  function render(data) {
    resultsEl.replaceChildren();
    const plural = data.count === 1 ? "result" : "results";
    setStatus(`${data.count} ${plural} in ${data.tookMs.toFixed(2)} ms (${data.mode})`);
    for (const hit of data.results) {
      const li = document.createElement("li");
      const h2 = document.createElement("h2");
      appendHighlighted(h2, hit.title || "(untitled)", hit.titleHighlights);
      const meta = document.createElement("div");
      meta.className = "meta";
      meta.textContent = `#${hit.rank} · score ${hit.score.toFixed(3)} · doc ${hit.id}`;
      const p = document.createElement("p");
      p.className = "snippet";
      appendHighlighted(p, hit.snippet, hit.snippetHighlights);
      li.append(h2, meta, p);
      resultsEl.appendChild(li);
    }
  }

  function currentMode() {
    const checked = form.querySelector('input[name="mode"]:checked');
    return checked ? checked.value : "keyword";
  }

  async function search(query, mode, pushHistory) {
    if (!query.trim()) {
      setStatus("Type something to search.");
      resultsEl.replaceChildren();
      return;
    }
    const params = new URLSearchParams({ q: query, k: "10", mode });
    if (pushHistory) history.pushState(null, "", "?" + params);
    setStatus("Searching…");
    try {
      const res = await fetch("/search?" + params, { headers: { Accept: "application/json" } });
      const data = await res.json();
      if (!res.ok) {
        resultsEl.replaceChildren();
        setStatus(data.message || `Request failed (${res.status})`, true);
        return;
      }
      render(data);
    } catch (e) {
      resultsEl.replaceChildren();
      setStatus("Could not reach the server.", true);
    }
  }

  form.addEventListener("submit", (e) => {
    e.preventDefault();
    search(input.value, currentMode(), true);
  });
  form.addEventListener("change", (e) => {
    if (e.target.name === "mode" && input.value.trim()) search(input.value, currentMode(), true);
  });

  function loadFromUrl() {
    const params = new URLSearchParams(location.search);
    const q = params.get("q") || "";
    const mode = params.get("mode");
    input.value = q;
    if (mode) {
      const radio = form.querySelector(`input[name="mode"][value="${CSS.escape(mode)}"]`);
      if (radio) radio.checked = true;
    }
    if (q) search(q, currentMode(), false);
  }
  window.addEventListener("popstate", loadFromUrl);
  loadFromUrl();

  // Exposed for the autocomplete module.
  window.quarry = { search, input, form };
})();

// Autocomplete: suggestions under the search box, with arrow keys, Enter and Escape.
(() => {
  "use strict";
  const { search, input, form } = window.quarry;
  const list = document.createElement("ul");
  list.className = "suggestions";
  list.id = "suggestions";
  list.setAttribute("role", "listbox");
  list.hidden = true;
  input.parentElement.appendChild(list);
  input.setAttribute("aria-autocomplete", "list");
  input.setAttribute("aria-controls", "suggestions");

  let items = [];
  let active = -1;
  let timer = null;
  let seq = 0;

  function close() {
    list.hidden = true;
    list.replaceChildren();
    items = [];
    active = -1;
  }

  function highlight(i) {
    active = i;
    [...list.children].forEach((li, j) => li.setAttribute("aria-selected", String(j === i)));
  }

  function choose(text) {
    input.value = text;
    close();
    const mode = form.querySelector('input[name="mode"]:checked')?.value || "keyword";
    search(text, mode, true);
  }

  async function fetchSuggestions() {
    const prefix = input.value;
    if (!prefix.trim() || /\s$/.test(prefix)) { close(); return; }
    const mine = ++seq;
    try {
      const res = await fetch("/autocomplete?" + new URLSearchParams({ prefix, limit: "8" }));
      if (!res.ok || mine !== seq) return;
      const data = await res.json();
      items = data.suggestions.map((s) => s.text);
      list.replaceChildren();
      items.forEach((text, i) => {
        const li = document.createElement("li");
        li.setAttribute("role", "option");
        li.textContent = text;
        li.addEventListener("mousedown", (e) => { e.preventDefault(); choose(text); });
        li.addEventListener("mouseenter", () => highlight(i));
        list.appendChild(li);
      });
      list.hidden = items.length === 0;
      active = -1;
    } catch (e) {
      close();
    }
  }

  input.addEventListener("input", () => {
    clearTimeout(timer);
    timer = setTimeout(fetchSuggestions, 120);
  });
  input.addEventListener("keydown", (e) => {
    if (list.hidden) return;
    if (e.key === "ArrowDown") { e.preventDefault(); highlight((active + 1) % items.length); }
    else if (e.key === "ArrowUp") { e.preventDefault(); highlight((active - 1 + items.length) % items.length); }
    else if (e.key === "Enter" && active >= 0) { e.preventDefault(); choose(items[active]); }
    else if (e.key === "Escape") { close(); }
  });
  input.addEventListener("blur", () => setTimeout(close, 100));
  form.addEventListener("submit", close);
})();
