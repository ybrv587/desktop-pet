// ─── DOM refs ───
const petEl       = document.getElementById('pet');
const petSvg      = document.getElementById('petSvg');
const petImg      = document.getElementById('petImg');
const bubble      = document.getElementById('bubble');
const bubbleText  = document.getElementById('bubbleText');
const overlay     = document.getElementById('overlay');
const settingsPanel = document.getElementById('settingsPanel');
const taskList    = document.getElementById('taskList');
const taskDialog  = document.getElementById('taskDialog');

// ─── State ───
let state = {
  greeting: '你好，有何指教',
  tasks: [
    { message: '快去喝水啦！', intervalSecs: 3600, elapsedSecs: 0 }
  ],
  customImage: null,       // base64 data URL or null
  petPos: { x: 0, y: 0 } // set on init
};

let editingTaskIndex = -1; // -1 = add new
let bubbleTimer = null;

// ─── Native bridge helpers ───
function nativeAvailable() {
  return typeof AndroidBridge !== 'undefined' && AndroidBridge;
}

function nativeGet(key, fallback) {
  try {
    const v = AndroidBridge.getData(key);
    if (v) return JSON.parse(v);
  } catch(e) {}
  return fallback;
}

function nativeSet(key, value) {
  try {
    AndroidBridge.setData(key, JSON.stringify(value));
  } catch(e) {}
}

// ─── Init ───
function init() {
  loadState();
  positionPetDefault();
  renderTaskList();
  updatePetAppearance();
  startTimer();
}

// ─── Persistence ───
function loadState() {
  try {
    let saved = null;
    if (nativeAvailable()) {
      saved = nativeGet('desktop_pet_state', null);
    }
    if (!saved) {
      const raw = localStorage.getItem('desktop_pet_state');
      saved = raw ? JSON.parse(raw) : null;
    }
    if (saved) {
      const parsed = JSON.parse(saved);
      state.greeting = parsed.greeting || state.greeting;
      state.tasks = (parsed.tasks && parsed.tasks.length > 0) ? parsed.tasks : state.tasks;
      // Reset elapsed on load
      state.tasks.forEach(t => t.elapsedSecs = 0);
      state.customImage = parsed.customImage || null;
      if (parsed.petPos) state.petPos = parsed.petPos;
    }
  } catch(e) { /* ignore */ }
}

function saveState() {
  const data = {
    greeting: state.greeting,
    tasks: state.tasks.map(t => ({ message: t.message, intervalSecs: t.intervalSecs })),
    customImage: state.customImage,
    petPos: state.petPos
  };
  try {
    localStorage.setItem('desktop_pet_state', JSON.stringify(data));
  } catch(e) { /* ignore */ }
  if (nativeAvailable()) {
    nativeSet('desktop_pet_state', data);
    // Sync task data separately for the background service
    nativeSet('task_data', data.tasks);
  }
}

// ─── Pet position ───
function positionPetDefault() {
  const pw = petEl.offsetWidth || 100;
  const ph = petEl.offsetHeight || 100;
  if (state.petPos.x || state.petPos.y) {
    // Restore saved position, clamped to screen
    petEl.style.left = Math.min(state.petPos.x, window.innerWidth - pw) + 'px';
    petEl.style.top  = Math.min(state.petPos.y, window.innerHeight - ph - 80) + 'px';
  } else {
    petEl.style.left = (window.innerWidth - pw) / 2 + 'px';
    petEl.style.top  = (window.innerHeight - ph - 120) + 'px';
  }
}

function savePetPosition() {
  state.petPos = {
    x: parseInt(petEl.style.left) || 0,
    y: parseInt(petEl.style.top) || 0
  };
  saveState();
}

// ─── Pet appearance ───
function updatePetAppearance() {
  if (state.customImage) {
    petSvg.style.display = 'none';
    petImg.style.display = 'block';
    petImg.src = state.customImage;
  } else {
    petImg.style.display = 'none';
    petSvg.style.display = 'block';
  }
}

// ─── Pet drag ───
let dragging = false;
let hasDragged = false;
let dragStartX, dragStartY, petStartX, petStartY;

petEl.addEventListener('pointerdown', (e) => {
  dragging = true;
  hasDragged = false;
  dragStartX = e.clientX;
  dragStartY = e.clientY;
  petStartX = parseInt(petEl.style.left) || 0;
  petStartY = parseInt(petEl.style.top) || 0;
  petEl.setPointerCapture(e.pointerId);
});

petEl.addEventListener('pointermove', (e) => {
  if (!dragging) return;
  const dx = e.clientX - dragStartX;
  const dy = e.clientY - dragStartY;
  if (Math.abs(dx) > 3 || Math.abs(dy) > 3) hasDragged = true;

  let nx = petStartX + dx;
  let ny = petStartY + dy;
  const pw = petEl.offsetWidth;
  const ph = petEl.offsetHeight;
  nx = Math.max(0, Math.min(nx, window.innerWidth - pw));
  ny = Math.max(0, Math.min(ny, window.innerHeight - ph - 60));
  petEl.style.left = nx + 'px';
  petEl.style.top  = ny + 'px';
});

petEl.addEventListener('pointerup', (e) => {
  if (!dragging) return;
  dragging = false;
  if (!hasDragged) {
    // Click — show greeting
    showGreeting();
  }
  savePetPosition();
});

// ─── Greeting / Reminder ───
function showGreeting() {
  showBubble(state.greeting);
  bouncePet();
}

function showReminder(message) {
  showBubble(message);
  bouncePet();
  // Also try web notification if page is hidden
  if (document.hidden && Notification.permission === 'granted') {
    new Notification('桌面宠物提醒', { body: message, icon: '/favicon.ico' });
  }
}

function showBubble(text) {
  bubbleText.textContent = text;

  // Position above pet
  const petLeft = parseInt(petEl.style.left) || 0;
  const petTop  = parseInt(petEl.style.top) || 0;
  const petW    = petEl.offsetWidth;

  // Temporarily show to measure
  bubble.classList.add('visible');
  bubble.style.visibility = 'hidden';
  const bubbleW = bubble.offsetWidth;
  const bubbleH = bubble.offsetHeight;
  bubble.style.visibility = '';

  let bx = petLeft + petW / 2 - bubbleW / 2;
  let by = petTop - bubbleH - 8;

  // Clamp to screen
  bx = Math.max(8, Math.min(bx, window.innerWidth - bubbleW - 8));
  by = Math.max(60, by);
  if (by < 60) by = petTop + petEl.offsetHeight + 8; // below if no room above

  bubble.style.left = bx + 'px';
  bubble.style.top  = by + 'px';
  bubble.classList.add('visible');

  // Auto-dismiss after 8 seconds if not dismissed
  clearTimeout(bubbleTimer);
  bubbleTimer = setTimeout(hideBubble, 8000);
}

function hideBubble() {
  bubble.classList.remove('visible');
}

function bouncePet() {
  petEl.classList.remove('bouncing');
  void petEl.offsetWidth; // reflow
  petEl.classList.add('bouncing');
}

// ─── Timer ───
let timerInterval = null;

function startTimer() {
  if (timerInterval) clearInterval(timerInterval);
  timerInterval = setInterval(() => {
    if (bubble.classList.contains('visible')) return; // don't stack

    for (const task of state.tasks) {
      task.elapsedSecs++;
      if (task.elapsedSecs >= task.intervalSecs) {
        task.elapsedSecs = 0;
        showReminder(task.message);
        break;
      }
    }
  }, 1000);
}

// ─── Notifications permission ───
function requestNotificationPermission() {
  if ('Notification' in window && Notification.permission === 'default') {
    Notification.requestPermission();
  }
}

// ─── Settings: open / close ───
document.getElementById('settingsBtn').addEventListener('click', openSettings);
document.getElementById('cancelSettingsBtn').addEventListener('click', closeSettings);
overlay.addEventListener('click', closeSettings);

function openSettings() {
  document.getElementById('greetingInput').value = state.greeting;
  renderTaskList();
  overlay.classList.remove('hidden');
  settingsPanel.classList.add('visible');
  settingsPanel.classList.remove('hidden');
}

function closeSettings() {
  overlay.classList.add('hidden');
  settingsPanel.classList.remove('visible');
  settingsPanel.classList.add('hidden');
  hideBubble();
}

// ─── Save settings ───
document.getElementById('saveSettingsBtn').addEventListener('click', () => {
  state.greeting = document.getElementById('greetingInput').value.trim() || '你好，有何指教';

  // Tasks already updated in-place via add/edit/delete, just save
  saveState();
  closeSettings();
  // Reset elapsed
  state.tasks.forEach(t => t.elapsedSecs = 0);
});

// ─── Task list rendering ───
function renderTaskList() {
  taskList.innerHTML = '';
  state.tasks.forEach((task, index) => {
    const li = document.createElement('li');
    const h = Math.floor(task.intervalSecs / 3600);
    const m = Math.floor((task.intervalSecs % 3600) / 60);
    const s = task.intervalSecs % 60;
    let timeStr = '';
    if (h > 0) timeStr += h + '时';
    if (m > 0) timeStr += m + '分';
    if (s > 0 || timeStr === '') timeStr += s + '秒';

    li.innerHTML = `
      <div class="task-info">
        <div class="task-msg">${escapeHtml(task.message)}</div>
        <div class="task-time">${timeStr}</div>
      </div>
      <div class="task-actions">
        <button class="edit-btn" data-index="${index}" title="编辑">&#9998;</button>
        <button class="del-btn" data-index="${index}" title="删除">&#10005;</button>
      </div>`;
    taskList.appendChild(li);
  });

  // Edit handlers
  taskList.querySelectorAll('.edit-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      editingTaskIndex = parseInt(btn.dataset.index);
      const t = state.tasks[editingTaskIndex];
      openTaskDialog(t);
    });
  });

  // Delete handlers
  taskList.querySelectorAll('.del-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      const idx = parseInt(btn.dataset.index);
      if (state.tasks.length <= 1) {
        showBubble('至少需要保留一个提醒任务');
        bouncePet();
        return;
      }
      state.tasks.splice(idx, 1);
      renderTaskList();
    });
  });
}

function escapeHtml(str) {
  const div = document.createElement('div');
  div.textContent = str;
  return div.innerHTML;
}

// ─── Task dialog ───
document.getElementById('addTaskBtn').addEventListener('click', () => {
  editingTaskIndex = -1;
  openTaskDialog({ message: '新提醒', intervalSecs: 3600 });
});

document.getElementById('taskDialogOk').addEventListener('click', () => {
  const msg = document.getElementById('taskMsgInput').value.trim() || '新提醒';
  const h = parseInt(document.getElementById('taskHour').value) || 0;
  const m = parseInt(document.getElementById('taskMin').value) || 0;
  const s = parseInt(document.getElementById('taskSec').value) || 0;
  const total = h * 3600 + m * 60 + s;
  const interval = total > 0 ? total : 60;

  const task = { message: msg, intervalSecs: interval, elapsedSecs: 0 };

  if (editingTaskIndex >= 0) {
    state.tasks[editingTaskIndex] = task;
  } else {
    state.tasks.push(task);
  }

  renderTaskList();
  closeTaskDialog();
});

document.getElementById('taskDialogCancel').addEventListener('click', closeTaskDialog);

function openTaskDialog(task) {
  document.getElementById('taskDialogTitle').textContent =
    editingTaskIndex >= 0 ? '编辑任务' : '添加任务';
  document.getElementById('taskMsgInput').value = task.message;
  const h = Math.floor(task.intervalSecs / 3600);
  const m = Math.floor((task.intervalSecs % 3600) / 60);
  const s = task.intervalSecs % 60;
  document.getElementById('taskHour').value = h;
  document.getElementById('taskMin').value = m;
  document.getElementById('taskSec').value = s;
  taskDialog.classList.remove('hidden');
}

function closeTaskDialog() {
  taskDialog.classList.add('hidden');
}

// ─── Bubble dismiss ───
document.getElementById('bubbleDismiss').addEventListener('click', hideBubble);
bubble.addEventListener('click', (e) => {
  if (e.target === bubble) hideBubble();
});

// ─── Image upload ───
document.getElementById('imageUploadBtn').addEventListener('click', () => {
  document.getElementById('imageUpload').click();
});
document.getElementById('imageUpload').addEventListener('change', (e) => {
  const file = e.target.files[0];
  if (!file) return;
  const reader = new FileReader();
  reader.onload = () => {
    state.customImage = reader.result;
    updatePetAppearance();
  };
  reader.readAsDataURL(file);
});
document.getElementById('imageResetBtn').addEventListener('click', () => {
  state.customImage = null;
  updatePetAppearance();
  document.getElementById('imageUpload').value = '';
});

// ─── Service Worker registration ───
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('sw.js').catch(() => {});
}

// ─── Handle resize ───
window.addEventListener('resize', () => {
  const pw = petEl.offsetWidth;
  const ph = petEl.offsetHeight;
  let l = parseInt(petEl.style.left) || 0;
  let t = parseInt(petEl.style.top) || 0;
  l = Math.min(l, window.innerWidth - pw);
  t = Math.min(t, window.innerHeight - ph - 60);
  petEl.style.left = Math.max(0, l) + 'px';
  petEl.style.top  = Math.max(0, t) + 'px';
  // Hide bubble on resize
  hideBubble();
});

// ─── Native callback (called by Android when notification tapped) ───
function onNativeReminder(msg) {
  showReminder(msg);
}

// ─── Boot ───
init();
