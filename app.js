"use strict";

const STORAGE_KEY = "oneplus-notebook:v1";
const colors = ["#111827", "#ef4444", "#f59e0b", "#10b981", "#2563eb", "#7c3aed", "#ec4899", "#ffffff"];
const defaultSettings = {
  pressure: true,
  palmRejection: true,
  barrelEraser: true,
  doubleTap: "eraser",
  hapticMs: 18,
};

const el = {
  app: document.getElementById("app"),
  screenTitle: document.getElementById("screenTitle"),
  saveStatus: document.getElementById("saveStatus"),
  backToShelf: document.getElementById("backToShelf"),
  darkModeToggle: document.getElementById("darkModeToggle"),
  settingsToggle: document.getElementById("settingsToggle"),
  closeSettings: document.getElementById("closeSettings"),
  settingsPanel: document.getElementById("settingsPanel"),
  newBookButton: document.getElementById("newBookButton"),
  shelfView: document.getElementById("shelfView"),
  editorView: document.getElementById("editorView"),
  bookShelf: document.getElementById("bookShelf"),
  bookSearch: document.getElementById("bookSearch"),
  bookDialog: document.getElementById("bookDialog"),
  bookForm: document.getElementById("bookForm"),
  cancelBookButton: document.getElementById("cancelBookButton"),
  newBookName: document.getElementById("newBookName"),
  newBookCover: document.getElementById("newBookCover"),
  colorGrid: document.getElementById("colorGrid"),
  sizeSlider: document.getElementById("sizeSlider"),
  hapticSlider: document.getElementById("hapticSlider"),
  undoButton: document.getElementById("undoButton"),
  clearPageButton: document.getElementById("clearPageButton"),
  prevPageButton: document.getElementById("prevPageButton"),
  nextPageButton: document.getElementById("nextPageButton"),
  addPageButton: document.getElementById("addPageButton"),
  bookTitleInput: document.getElementById("bookTitleInput"),
  pageIndicator: document.getElementById("pageIndicator"),
  pageFrame: document.getElementById("pageFrame"),
  canvas: document.getElementById("paperCanvas"),
  selectionBox: document.getElementById("selectionBox"),
  pressureToggle: document.getElementById("pressureToggle"),
  palmToggle: document.getElementById("palmToggle"),
  barrelToggle: document.getElementById("barrelToggle"),
  doubleTapSelect: document.getElementById("doubleTapSelect"),
};

const ctx = el.canvas.getContext("2d", { alpha: true });

let state = loadState();
let activeTool = "pen";
let activeColor = colors[0];
let activeSize = 5;
let currentStroke = null;
let currentPointerId = null;
let selectionStart = null;
let selectedStrokeIds = new Set();
let selectedRect = null;
let moveStart = null;
let lastTap = { time: 0, x: 0, y: 0 };
let saveTimer = 0;
let view = "shelf";

function uid(prefix) {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

function starterBook() {
  return {
    id: uid("book"),
    title: "OnePlus Pad Ideas",
    cover: "cover-ink",
    pageIndex: 0,
    updatedAt: Date.now(),
    pages: [{ id: uid("page"), strokes: [] }],
  };
}

function loadState() {
  const fallback = {
    theme: window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light",
    settings: { ...defaultSettings },
    activeBookId: null,
    books: [],
  };

  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || "null");
    const next = saved && typeof saved === "object" ? { ...fallback, ...saved } : fallback;
    next.settings = { ...defaultSettings, ...(next.settings || {}) };
    if (!Array.isArray(next.books) || next.books.length === 0) {
      next.books = [starterBook()];
    }
    next.books.forEach((book) => {
      book.pages = Array.isArray(book.pages) && book.pages.length ? book.pages : [{ id: uid("page"), strokes: [] }];
      book.pageIndex = Math.min(Math.max(book.pageIndex || 0, 0), book.pages.length - 1);
      book.updatedAt = book.updatedAt || Date.now();
    });
    return next;
  } catch {
    fallback.books = [starterBook()];
    return fallback;
  }
}

function markDirty(message = "Saving...") {
  el.saveStatus.textContent = message;
  window.clearTimeout(saveTimer);
  saveTimer = window.setTimeout(saveNow, 260);
}

function saveNow() {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  el.saveStatus.textContent = `Autosaved ${new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`;
}

function vibrate(multiplier = 1) {
  const ms = Number(state.settings.hapticMs) * multiplier;
  if (ms > 0 && "vibrate" in navigator) {
    navigator.vibrate(Math.min(120, Math.round(ms)));
  }
}

function activeBook() {
  return state.books.find((book) => book.id === state.activeBookId) || state.books[0];
}

function activePage() {
  const book = activeBook();
  return book.pages[book.pageIndex];
}

function showShelf() {
  view = "shelf";
  state.activeBookId = null;
  el.shelfView.classList.remove("hidden");
  el.editorView.classList.add("hidden");
  el.backToShelf.classList.add("hidden");
  el.newBookButton.classList.remove("hidden");
  el.screenTitle.textContent = "Notebook Shelf";
  selectedStrokeIds.clear();
  selectedRect = null;
  renderShelf();
  markDirty();
}

function showEditor(bookId) {
  view = "editor";
  state.activeBookId = bookId;
  const book = activeBook();
  el.shelfView.classList.add("hidden");
  el.editorView.classList.remove("hidden");
  el.backToShelf.classList.remove("hidden");
  el.newBookButton.classList.add("hidden");
  el.screenTitle.textContent = book.title;
  el.bookTitleInput.value = book.title;
  selectedStrokeIds.clear();
  selectedRect = null;
  resizeCanvas();
  renderPage();
  updatePageMeta();
  markDirty();
}

function renderShelf() {
  const query = el.bookSearch.value.trim().toLowerCase();
  const books = state.books.filter((book) => book.title.toLowerCase().includes(query));
  el.bookShelf.innerHTML = "";

  books.forEach((book) => {
    const card = document.createElement("button");
    card.className = "book-card";
    card.type = "button";
    card.innerHTML = `
      <div class="book-cover ${book.cover}">
        <div class="book-spine-lines" aria-hidden="true"><span></span><span></span><span></span></div>
        <div>
          <div class="book-name"></div>
          <div class="book-pages"></div>
        </div>
      </div>
      <div class="book-caption"></div>
    `;
    card.querySelector(".book-name").textContent = book.title;
    card.querySelector(".book-pages").textContent = `${book.pages.length} ${book.pages.length === 1 ? "page" : "pages"}`;
    card.querySelector(".book-caption").textContent = `Updated ${new Date(book.updatedAt).toLocaleDateString()}`;
    card.addEventListener("click", () => showEditor(book.id));
    el.bookShelf.append(card);
  });
}

function renderColors() {
  el.colorGrid.innerHTML = "";
  colors.forEach((color) => {
    const button = document.createElement("button");
    button.className = `color-swatch${color === activeColor ? " active" : ""}`;
    button.type = "button";
    button.style.background = color;
    button.setAttribute("aria-label", `Use color ${color}`);
    button.title = color;
    button.addEventListener("click", () => {
      activeColor = color;
      renderColors();
      vibrate(0.6);
    });
    el.colorGrid.append(button);
  });
}

function setTool(tool) {
  activeTool = tool;
  document.querySelectorAll(".tool-button").forEach((button) => {
    button.classList.toggle("active", button.dataset.tool === tool);
  });
  if (tool !== "select") {
    selectedStrokeIds.clear();
    selectedRect = null;
    updateSelectionBox();
  }
  vibrate(0.7);
}

function resizeCanvas() {
  const rect = el.pageFrame.getBoundingClientRect();
  const scale = window.devicePixelRatio || 1;
  const width = Math.max(1, Math.floor(rect.width * scale));
  const height = Math.max(1, Math.floor(rect.height * scale));
  if (el.canvas.width !== width || el.canvas.height !== height) {
    el.canvas.width = width;
    el.canvas.height = height;
  }
  ctx.setTransform(scale, 0, 0, scale, 0, 0);
  renderPage();
}

function pointFromEvent(event) {
  const rect = el.canvas.getBoundingClientRect();
  const x = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width));
  const y = Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height));
  return {
    x,
    y,
    pressure: event.pressure && event.pressure > 0 ? event.pressure : 0.55,
    tiltX: event.tiltX || 0,
    tiltY: event.tiltY || 0,
  };
}

function denormalize(point) {
  const rect = el.canvas.getBoundingClientRect();
  return { x: point.x * rect.width, y: point.y * rect.height };
}

function drawStroke(stroke) {
  if (!stroke.points || stroke.points.length < 1) return;

  ctx.save();
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  ctx.globalCompositeOperation = stroke.tool === "eraser" ? "destination-out" : "source-over";
  ctx.strokeStyle = stroke.color;
  ctx.globalAlpha = stroke.tool === "highlighter" ? 0.34 : 1;

  for (let index = 1; index < stroke.points.length; index += 1) {
    const prev = stroke.points[index - 1];
    const next = stroke.points[index];
    const a = denormalize(prev);
    const b = denormalize(next);
    const pressure = state.settings.pressure ? Math.max(0.28, next.pressure || 0.55) : 0.75;
    const tiltBoost = stroke.tool === "highlighter" ? 1.7 : 1 + Math.min(0.35, (Math.abs(next.tiltX) + Math.abs(next.tiltY)) / 180);
    ctx.lineWidth = Math.max(1, stroke.size * pressure * tiltBoost);
    ctx.beginPath();
    ctx.moveTo(a.x, a.y);
    ctx.lineTo(b.x, b.y);
    ctx.stroke();
  }

  if (stroke.points.length === 1) {
    const only = denormalize(stroke.points[0]);
    ctx.fillStyle = stroke.tool === "eraser" ? "rgba(0,0,0,1)" : stroke.color;
    ctx.globalCompositeOperation = stroke.tool === "eraser" ? "destination-out" : "source-over";
    ctx.beginPath();
    ctx.arc(only.x, only.y, Math.max(1, stroke.size / 2), 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.restore();
}

function renderPage() {
  const rect = el.canvas.getBoundingClientRect();
  ctx.clearRect(0, 0, rect.width, rect.height);
  if (view !== "editor") return;
  activePage().strokes.forEach(drawStroke);
  updateSelectionBox();
}

function updatePageMeta() {
  const book = activeBook();
  el.screenTitle.textContent = book.title;
  el.bookTitleInput.value = book.title;
  el.pageIndicator.textContent = `Page ${book.pageIndex + 1} of ${book.pages.length}`;
  el.prevPageButton.disabled = book.pageIndex === 0;
  el.nextPageButton.disabled = book.pageIndex === book.pages.length - 1;
}

function animatePage(direction) {
  el.pageFrame.classList.remove("turn-next", "turn-prev");
  void el.pageFrame.offsetWidth;
  el.pageFrame.classList.add(direction === "next" ? "turn-next" : "turn-prev");
  window.setTimeout(() => el.pageFrame.classList.remove("turn-next", "turn-prev"), 430);
}

function changePage(direction) {
  const book = activeBook();
  const nextIndex = book.pageIndex + direction;
  if (nextIndex < 0 || nextIndex >= book.pages.length) return;
  book.pageIndex = nextIndex;
  book.updatedAt = Date.now();
  selectedStrokeIds.clear();
  selectedRect = null;
  animatePage(direction > 0 ? "next" : "prev");
  renderPage();
  updatePageMeta();
  markDirty();
  vibrate(0.8);
}

function addPage() {
  const book = activeBook();
  book.pages.splice(book.pageIndex + 1, 0, { id: uid("page"), strokes: [] });
  book.pageIndex += 1;
  book.updatedAt = Date.now();
  selectedStrokeIds.clear();
  selectedRect = null;
  animatePage("next");
  renderPage();
  updatePageMeta();
  markDirty("New page saved");
  vibrate(1);
}

function strokeBounds(stroke) {
  const xs = stroke.points.map((point) => point.x);
  const ys = stroke.points.map((point) => point.y);
  return {
    left: Math.min(...xs),
    right: Math.max(...xs),
    top: Math.min(...ys),
    bottom: Math.max(...ys),
  };
}

function rectFromPoints(a, b) {
  return {
    left: Math.min(a.x, b.x),
    right: Math.max(a.x, b.x),
    top: Math.min(a.y, b.y),
    bottom: Math.max(a.y, b.y),
  };
}

function strokeTouchesRect(stroke, rect) {
  if (stroke.tool === "eraser") return false;
  return stroke.points.some((point) => (
    point.x >= rect.left &&
    point.x <= rect.right &&
    point.y >= rect.top &&
    point.y <= rect.bottom
  ));
}

function pointInsideRect(point, rect) {
  return rect &&
    point.x >= rect.left &&
    point.x <= rect.right &&
    point.y >= rect.top &&
    point.y <= rect.bottom;
}

function updateSelectedRectFromStrokes() {
  const selected = activePage().strokes.filter((stroke) => selectedStrokeIds.has(stroke.id));
  if (!selected.length) {
    selectedRect = null;
    return;
  }
  const bounds = selected.map(strokeBounds);
  selectedRect = {
    left: Math.min(...bounds.map((bound) => bound.left)),
    right: Math.max(...bounds.map((bound) => bound.right)),
    top: Math.min(...bounds.map((bound) => bound.top)),
    bottom: Math.max(...bounds.map((bound) => bound.bottom)),
  };
}

function updateSelectionBox() {
  if (!selectedRect || view !== "editor") {
    el.selectionBox.classList.add("hidden");
    return;
  }

  const frame = el.pageFrame.getBoundingClientRect();
  el.selectionBox.classList.remove("hidden");
  el.selectionBox.style.left = `${selectedRect.left * frame.width}px`;
  el.selectionBox.style.top = `${selectedRect.top * frame.height}px`;
  el.selectionBox.style.width = `${Math.max(4, (selectedRect.right - selectedRect.left) * frame.width)}px`;
  el.selectionBox.style.height = `${Math.max(4, (selectedRect.bottom - selectedRect.top) * frame.height)}px`;
}

function beginSelection(event) {
  const point = pointFromEvent(event);
  if (selectedStrokeIds.size && pointInsideRect(point, selectedRect)) {
    moveStart = point;
    return;
  }
  selectedStrokeIds.clear();
  selectionStart = point;
  selectedRect = { left: point.x, right: point.x, top: point.y, bottom: point.y };
  updateSelectionBox();
}

function updateSelection(event) {
  const point = pointFromEvent(event);
  if (moveStart) {
    const dx = point.x - moveStart.x;
    const dy = point.y - moveStart.y;
    activePage().strokes.forEach((stroke) => {
      if (!selectedStrokeIds.has(stroke.id)) return;
      stroke.points.forEach((strokePoint) => {
        strokePoint.x = Math.min(1, Math.max(0, strokePoint.x + dx));
        strokePoint.y = Math.min(1, Math.max(0, strokePoint.y + dy));
      });
    });
    moveStart = point;
    updateSelectedRectFromStrokes();
    renderPage();
    markDirty();
    return;
  }
  if (!selectionStart) return;
  selectedRect = rectFromPoints(selectionStart, point);
  updateSelectionBox();
}

function finishSelection() {
  if (moveStart) {
    moveStart = null;
    markDirty("Selection moved");
    return;
  }
  if (!selectionStart || !selectedRect) return;
  activePage().strokes.forEach((stroke) => {
    if (strokeTouchesRect(stroke, selectedRect)) {
      selectedStrokeIds.add(stroke.id);
    }
  });
  updateSelectedRectFromStrokes();
  selectionStart = null;
  updateSelectionBox();
  vibrate(0.8);
}

function handleDoubleTap(point) {
  const action = state.settings.doubleTap;
  if (action === "none") return;
  if (action === "eraser") {
    setTool(activeTool === "eraser" ? "pen" : "eraser");
  } else if (action === "color") {
    const nextIndex = (colors.indexOf(activeColor) + 1) % colors.length;
    activeColor = colors[nextIndex];
    renderColors();
    vibrate(1);
  } else if (action === "page") {
    addPage();
  }
  lastTap = { time: 0, x: point.x, y: point.y };
}

function detectDoubleTap(point) {
  const now = performance.now();
  const distance = Math.hypot(point.x - lastTap.x, point.y - lastTap.y);
  if (now - lastTap.time < 340 && distance < 0.045) {
    handleDoubleTap(point);
    return true;
  }
  lastTap = { time: now, x: point.x, y: point.y };
  return false;
}

function beginStroke(event) {
  if (state.settings.palmRejection && event.pointerType === "touch" && currentPointerId !== null) {
    return;
  }

  const point = pointFromEvent(event);
  if ((event.pointerType === "pen" || event.pointerType === "touch") && detectDoubleTap(point)) {
    event.preventDefault();
    return;
  }

  currentPointerId = event.pointerId;
  el.canvas.setPointerCapture(event.pointerId);

  if (activeTool === "select") {
    beginSelection(event);
    event.preventDefault();
    return;
  }

  const barrelErase = state.settings.barrelEraser && event.pointerType === "pen" && ((event.buttons & 2) === 2 || event.button === 2);
  const tool = barrelErase ? "eraser" : activeTool;
  currentStroke = {
    id: uid("stroke"),
    tool,
    color: tool === "eraser" ? "#000000" : activeColor,
    size: tool === "eraser" ? activeSize * 2.4 : activeSize,
    points: [point],
  };
  activePage().strokes.push(currentStroke);
  renderPage();
  event.preventDefault();
}

function continueStroke(event) {
  if (currentPointerId !== event.pointerId) return;
  if (activeTool === "select") {
    updateSelection(event);
    event.preventDefault();
    return;
  }
  if (!currentStroke) return;
  currentStroke.points.push(pointFromEvent(event));
  renderPage();
  markDirty();
  event.preventDefault();
}

function endStroke(event) {
  if (currentPointerId !== event.pointerId) return;
  if (activeTool === "select") {
    finishSelection();
  } else if (currentStroke) {
    currentStroke = null;
    activeBook().updatedAt = Date.now();
    markDirty();
  }
  currentPointerId = null;
  event.preventDefault();
}

function undo() {
  const page = activePage();
  page.strokes.pop();
  selectedStrokeIds.clear();
  selectedRect = null;
  activeBook().updatedAt = Date.now();
  renderPage();
  markDirty("Undo saved");
  vibrate(0.6);
}

function clearPage() {
  if (!activePage().strokes.length) return;
  if (!window.confirm("Clear this page?")) return;
  activePage().strokes = [];
  selectedStrokeIds.clear();
  selectedRect = null;
  activeBook().updatedAt = Date.now();
  renderPage();
  markDirty("Page cleared");
  vibrate(1);
}

function createBook(title, cover) {
  const book = {
    id: uid("book"),
    title: title.trim() || "Untitled Book",
    cover,
    pageIndex: 0,
    updatedAt: Date.now(),
    pages: [{ id: uid("page"), strokes: [] }],
  };
  state.books.unshift(book);
  markDirty("Book created");
  showEditor(book.id);
}

function bindEvents() {
  el.newBookButton.addEventListener("click", () => {
    el.newBookName.value = "Studio Notes";
    el.bookDialog.showModal();
    el.newBookName.select();
  });
  el.cancelBookButton.addEventListener("click", () => el.bookDialog.close());
  el.bookForm.addEventListener("submit", (event) => {
    event.preventDefault();
    createBook(el.newBookName.value, el.newBookCover.value);
    el.bookDialog.close();
  });
  el.backToShelf.addEventListener("click", showShelf);
  el.bookSearch.addEventListener("input", renderShelf);
  el.darkModeToggle.addEventListener("click", () => {
    state.theme = state.theme === "dark" ? "light" : "dark";
    document.documentElement.dataset.theme = state.theme;
    markDirty("Theme saved");
    vibrate(0.5);
  });
  el.settingsToggle.addEventListener("click", () => el.settingsPanel.classList.toggle("hidden"));
  el.closeSettings.addEventListener("click", () => el.settingsPanel.classList.add("hidden"));

  document.querySelectorAll(".tool-button").forEach((button) => {
    button.addEventListener("click", () => setTool(button.dataset.tool));
  });
  el.sizeSlider.addEventListener("input", () => {
    activeSize = Number(el.sizeSlider.value);
  });
  el.hapticSlider.addEventListener("input", () => {
    state.settings.hapticMs = Number(el.hapticSlider.value);
    markDirty("Haptics saved");
  });
  el.pressureToggle.addEventListener("change", () => {
    state.settings.pressure = el.pressureToggle.checked;
    markDirty("Stylus settings saved");
  });
  el.palmToggle.addEventListener("change", () => {
    state.settings.palmRejection = el.palmToggle.checked;
    markDirty("Stylus settings saved");
  });
  el.barrelToggle.addEventListener("change", () => {
    state.settings.barrelEraser = el.barrelToggle.checked;
    markDirty("Stylus settings saved");
  });
  el.doubleTapSelect.addEventListener("change", () => {
    state.settings.doubleTap = el.doubleTapSelect.value;
    markDirty("Double tap saved");
  });

  el.undoButton.addEventListener("click", undo);
  el.clearPageButton.addEventListener("click", clearPage);
  el.prevPageButton.addEventListener("click", () => changePage(-1));
  el.nextPageButton.addEventListener("click", () => changePage(1));
  el.addPageButton.addEventListener("click", addPage);
  el.bookTitleInput.addEventListener("input", () => {
    const book = activeBook();
    book.title = el.bookTitleInput.value.trim() || "Untitled Book";
    book.updatedAt = Date.now();
    el.screenTitle.textContent = book.title;
    markDirty("Title saved");
  });

  el.canvas.addEventListener("pointerdown", beginStroke);
  el.canvas.addEventListener("pointermove", continueStroke);
  el.canvas.addEventListener("pointerup", endStroke);
  el.canvas.addEventListener("pointercancel", endStroke);
  el.canvas.addEventListener("contextmenu", (event) => event.preventDefault());

  window.addEventListener("resize", resizeCanvas);
  window.addEventListener("beforeunload", saveNow);
  new ResizeObserver(resizeCanvas).observe(el.pageFrame);
}

function init() {
  document.documentElement.dataset.theme = state.theme;
  el.pressureToggle.checked = state.settings.pressure;
  el.palmToggle.checked = state.settings.palmRejection;
  el.barrelToggle.checked = state.settings.barrelEraser;
  el.doubleTapSelect.value = state.settings.doubleTap;
  el.hapticSlider.value = state.settings.hapticMs;
  renderColors();
  bindEvents();
  renderShelf();
  saveNow();

  if ("serviceWorker" in navigator && location.protocol.startsWith("http")) {
    navigator.serviceWorker.register("service-worker.js").catch(() => {});
  }
}

init();
