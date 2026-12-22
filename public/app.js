'use strict';

// The authenticated /api/products endpoint is a seller-management endpoint.
// It is used here for the seller's catalogue preview after login. A separate
// public catalogue endpoint is still required for unauthenticated shoppers.


// Seller dashboard catalogue — authenticated API
const products = [];

// Buyer storefront catalogue — public API
const storefrontProducts = [];

let cart = [];
try {
  cart = JSON.parse(sessionStorage.getItem('noorCart') || '[]');
  if (!Array.isArray(cart)) cart = [];
} catch { cart = []; }
cart = cart.map((item) => ({ ...item, key: item.key || `${item.id}||` }));
let currentProduct = null;
let activeQuery = '';

const byId = (id) => document.getElementById(id);
const money = (value) => `$${Number(value || 0).toFixed(2)}`;

function showDashboard() {
  const dashboard = byId('seller-dashboard');
  const storefront = byId('storefront-main');
  const footer = byId('storefront-footer');
  if (dashboard) dashboard.hidden = false;
  if (storefront) storefront.hidden = true;
  if (footer) footer.hidden = true;
  const snapFloat = byId('snap-float');
  if (snapFloat) snapFloat.hidden = true;
  setDashboardTab('overview');
  restoreStoreSetup();
}

function showStorefront() {
  const dashboard = byId('seller-dashboard');
  const storefront = byId('storefront-main');
  const footer = byId('storefront-footer');
  if (dashboard) dashboard.hidden = true;
  if (storefront) storefront.hidden = false;
  if (footer) footer.hidden = false;
  const snapFloat = byId('snap-float');
  if (snapFloat) snapFloat.hidden = false;
}

function setDashboardTab(tab) {
  const validTabs = ['overview', 'products', 'add-product', 'store-setup', 'orders'];
  const selected = validTabs.includes(tab) ? tab : 'overview';
  if (selected === 'orders') { loadOrders(); loadPaymentSettings(); }

  validTabs.forEach((name) => {
    const view = byId(`dashboard-${name}`);
    if (view) view.hidden = name !== selected;
  });

  document.querySelectorAll('[data-dashboard-tab]').forEach((button) => {
    const active = button.dataset.dashboardTab === selected;
    if (button.closest('.dashboard-nav')) {
      if (active) button.setAttribute('aria-current', 'page');
      else button.removeAttribute('aria-current');
    }
  });
}

function renderDashboardProducts() {
  const list = byId('dashboard-product-list');
  if (!list) return;

  const totalProducts = byId('dashboard-product-count');
  const stockCount = byId('dashboard-stock-count');
  const lowStock = byId('dashboard-low-stock');

  if (totalProducts) totalProducts.textContent = String(products.length);
  if (stockCount) {
    stockCount.textContent = String(
      products.reduce((sum, product) => sum + Math.max(0, Number(product.quantity || 0)), 0)
    );
  }
  if (lowStock) {
    lowStock.textContent = String(
      products.filter((product) => Number(product.quantity || 0) <= 5).length
    );
  }

  if (!products.length) {
    list.innerHTML = '<p class="dashboard-muted">No products yet. Add your first product to get started.</p>';
    return;
  }

  list.replaceChildren();
  products.forEach((product) => {
    const row = document.createElement('article');
    row.className = 'dashboard-product-row';

    const details = document.createElement('div');
    const name = document.createElement('strong');
    name.textContent = product.name || 'Untitled product';
    const meta = document.createElement('p');
    meta.className = 'dashboard-muted';
    meta.textContent = `${money(product.price)} · ${Number(product.quantity || 0)} in stock`;
    details.append(name, meta);

    const image = makeImage(product, 'dashboard-product-thumb');
    const actions = document.createElement('div');
    actions.className = 'dashboard-row-actions';
    const del = document.createElement('button');
    del.type = 'button';
    del.dataset.deleteProduct = String(product.id);
    del.textContent = 'Delete';
    const edit = document.createElement('button');
    edit.type = 'button';
    edit.dataset.editProduct = String(product.id);
    edit.textContent = 'Edit';
    actions.append(edit, del);
    row.append(image, details, actions);
    list.appendChild(row);
  });
}

function imageUrlFor(product) {
  const first = Array.isArray(product.images) ? product.images[0] : null;
  if (!first) return '';
  if (typeof first === 'string') return first;
  return first.imageUrl || first.url || first.path || first.filePath || '';
}

function makeImage(product, className = '') {
  const url = imageUrlFor(product);
  if (url) {
    const img = document.createElement('img');
    img.src = url.startsWith('/') ? url : `/${url}`;
    img.alt = product.name || 'Noor Deal product';
    img.loading = 'lazy';
    img.onerror = () => { img.replaceWith(makePlaceholder(product)); };
    return img;
  }
  return makePlaceholder(product, className);
}

function makePlaceholder(product, className = '') {
  const box = document.createElement('div');
  box.className = `snap-product-thumb ${className}`.trim();
  box.textContent = (product.name || 'ND').trim().charAt(0).toUpperCase();
  return box;
}


function renderProducts() {
  const grid = byId('product-grid');
  if (!grid) return;
  const query = activeQuery.toLowerCase();

  const filtered = storefrontProducts.filter((product) =>
    String(product.name || '').toLowerCase().includes(query) ||
    String(product.description || '').toLowerCase().includes(query)
  );

  if (!storefrontProducts.length) {
    grid.innerHTML = '<div class="empty-products"><span class="empty-mark">ND</span><p>THE COLLECTION IS BEING PREPARED</p><small>Products will appear here when the store catalogue is ready.</small></div>';
    return;
  }

  if (!filtered.length) {
    grid.innerHTML = '<div class="snap-empty">No products match your search.</div>';
    return;
  }

  grid.replaceChildren();
  filtered.forEach((product, index) => {
    const card = document.createElement('article');
    card.className = 'product-card';
    card.style.setProperty('--i', String(Math.min(index, 12)));

    const imageButton = document.createElement('button');
    imageButton.type = 'button';
    imageButton.className = 'product-image snap-product-grid-image';
    imageButton.dataset.product = String(product.id);
    imageButton.setAttribute('aria-label', `View ${product.name}`);
    imageButton.appendChild(makeImage(product));
    const created = Date.parse(product.createdAt || '');
    if (created && Date.now() - created < 14 * 86400000) {
      const badge = document.createElement('span');
      badge.className = 'new-badge';
      badge.textContent = 'NEW';
      imageButton.appendChild(badge);
    }

    const body = document.createElement('div');
    body.className = 'product-card-body';
    const name = document.createElement('h3');
    name.textContent = product.name || 'Untitled product';
    const price = document.createElement('p');
    price.textContent = money(product.price);
    const add = document.createElement('button');
    add.type = 'button';
    add.dataset.add = String(product.id);
    const soldOut = Number(product.quantity || 0) <= 0;
    add.disabled = soldOut;
    add.textContent = soldOut ? 'Sold out' : 'Add to bag';
    body.append(name, price, add);
    card.append(imageButton, body);
    grid.appendChild(card);
  });
}

async function loadPublicProducts() {
  const pathParts = window.location.pathname.split('/').filter(Boolean);

  // Expected public URL: /store/noor-deal
  const slug = pathParts[0] === 'store' ? pathParts[1] : null;

  if (!slug) {
    console.warn('No storefront slug found in the URL.');
    renderProducts();
    return;
  }

  try {
    const response = await fetch(
      `/api/public/stores/${encodeURIComponent(slug)}`
    );

    const result = await response.json();

    if (!response.ok || !result.success) {
      throw new Error(result.message || 'Unable to load storefront');
    }

    storefrontProducts.splice(
      0,
      storefrontProducts.length,
      ...(Array.isArray(result.products) ? result.products : [])
    );

    renderProducts();

    console.log(
      `Loaded ${storefrontProducts.length} products for ${result.store.name}`
    );

  } catch (error) {
    console.error('[PUBLIC STOREFRONT]', error);

    storefrontProducts.length = 0;
    renderProducts();

    showToast('Unable to load the store catalogue');
  }
}

async function loadProducts() {
  const token = localStorage.getItem('snapstoreToken');
  if (!token) return;

  try {
    const response = await fetch('/api/products', {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` }
    });
    const result = await response.json();
    if (!response.ok) {
      if (response.status === 401 || response.status === 403) {
        localStorage.removeItem('snapstoreToken');
        localStorage.removeItem('snapstoreAccount');
        products.splice(0, products.length);
        renderDashboardProducts();
        showStorefront();
      }
      throw new Error(result.message || `Unable to load products (${response.status})`);
    }
    products.splice(0, products.length, ...(Array.isArray(result.products) ? result.products : []));
    renderDashboardProducts();
  } catch (error) {
    console.error('Product loading failed:', error);
    showToast(error.message || 'Could not load the catalogue');
  }
}


function commaSeparatedValues(value) {
  return String(value || '')
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
    .slice(0, 30);
}

async function readApiResponse(response, fallbackMessage) {
  let result = {};
  try {
    result = await response.json();
  } catch {
    throw new Error(fallbackMessage);
  }
  if (!response.ok) {
    throw new Error(result.message || `${fallbackMessage} (${response.status})`);
  }
  return result;
}

let editingProductId = null;

function resetProductForm() {
  editingProductId = null;
  const title = byId('product-form-title');
  const submit = byId('seller-product-submit');
  if (title) title.textContent = 'Add a product.';
  if (submit) submit.textContent = 'SAVE PRODUCT ↗';
}

function startEditProduct(id) {
  const product = products.find((item) => String(item.id) === String(id));
  if (!product) return;
  editingProductId = product.id;
  byId('seller-product-name').value = product.name || '';
  byId('seller-product-description').value = product.description || '';
  byId('seller-product-price').value = product.price ?? '';
  byId('seller-product-quantity').value = product.quantity ?? '';
  byId('seller-product-sizes').value = (product.sizes || []).join(', ');
  byId('seller-product-colors').value = (product.colors || []).join(', ');
  byId('seller-product-title');
  const title = byId('product-form-title');
  const submit = byId('seller-product-submit');
  const preview = byId('seller-image-preview');
  const status = byId('seller-product-status');
  if (title) title.textContent = 'Edit product.';
  if (submit) submit.textContent = 'UPDATE PRODUCT ↗';
  if (preview) preview.textContent = 'Choose an image only if you want to add another one.';
  if (status) { status.textContent = ''; status.className = 'dashboard-status'; }
  setDashboardTab('add-product');
}

async function createSellerProduct(event) {
  event.preventDefault();

  const form = byId('seller-product-form');
  const status = byId('seller-product-status');
  const submit = byId('seller-product-submit');
  const imageInput = byId('seller-product-image');
  const token = localStorage.getItem('snapstoreToken');

  if (!form || !status || !submit) return;

  if (!token) {
    status.textContent = 'Your seller session has expired. Please log in again.';
    return;
  }

  const imageFile = imageInput?.files?.[0] || null;
  if (imageFile && imageFile.size > 5 * 1024 * 1024) {
    status.textContent = 'The image must be 5 MB or smaller.';
    status.className = 'dashboard-status error';
    return;
  }

  const payload = {
    name: byId('seller-product-name').value.trim(),
    description: byId('seller-product-description').value.trim(),
    price: Number(byId('seller-product-price').value),
    quantity: Number(byId('seller-product-quantity').value),
    sizes: commaSeparatedValues(byId('seller-product-sizes').value),
    colors: commaSeparatedValues(byId('seller-product-colors').value)
  };

  if (!payload.name) {
    status.textContent = 'Please enter a product name.';
    return;
  }
  if (!Number.isFinite(payload.price) || payload.price < 0) {
    status.textContent = 'Please enter a valid price.';
    return;
  }
  if (!Number.isInteger(payload.quantity) || payload.quantity < 0) {
    status.textContent = 'Please enter a whole-number quantity.';
    return;
  }

  submit.disabled = true;
  submit.textContent = 'SAVING PRODUCT...';
  status.className = 'dashboard-status';
  status.textContent = 'Saving your product...';

  let createdProduct = null;

  try {
    const editing = editingProductId;
    const createResponse = await fetch(editing ? `/api/products/${encodeURIComponent(editing)}` : '/api/products', {
      method: editing ? 'PUT' : 'POST',
      headers: {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify(payload)
    });

    const createResult = await readApiResponse(createResponse, 'Unable to create product');
    createdProduct = createResult.product;

    if (!createdProduct || createdProduct.id == null) {
      throw new Error('The server created a response without returning the product ID.');
    }

    let imageError = null;

    if (imageFile) {
      try {
        const uploadBlob = await shrinkImage(imageFile);
        const imageResponse = await fetch(
          `/api/products/${encodeURIComponent(createdProduct.id)}/images`,
          {
            method: 'POST',
            headers: {
              'Authorization': `Bearer ${token}`,
              'Content-Type': uploadBlob.type || 'application/octet-stream'
            },
            body: uploadBlob
          }
        );
        await readApiResponse(imageResponse, 'Product was created, but the image upload failed');
      } catch (error) {
        imageError = error;
      }
    }

    await loadProducts();
    form.reset();
    resetProductForm();

    const preview = byId('seller-image-preview');
    if (preview) preview.textContent = 'No image selected.';

    if (imageError) {
      status.className = 'dashboard-status error';
      status.textContent = `Product saved, but its image could not be uploaded: ${imageError.message}`;
    } else {
      status.className = 'dashboard-status success';
      status.textContent = 'Product saved successfully.';
    }

    setDashboardTab('products');
  } catch (error) {
    status.className = 'dashboard-status error';
    status.textContent = createdProduct
      ? `Product was created, but something went wrong afterwards: ${error.message}`
      : (error.message || 'Unable to save product.');
    if (createdProduct) await loadProducts();
  } finally {
    submit.disabled = false;
    submit.textContent = editingProductId ? 'UPDATE PRODUCT ↗' : 'SAVE PRODUCT ↗';
  }
}

async function deleteSellerProduct(id) {
  const product = products.find((item) => String(item.id) === String(id));
  if (!window.confirm(`Delete "${product?.name || 'this product'}"? This cannot be undone.`)) return;
  const token = localStorage.getItem('snapstoreToken');
  if (!token) { showToast('Your session has expired. Please log in again.'); return; }
  try {
    const response = await fetch(`/api/products/${encodeURIComponent(id)}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}` }
    });
    await readApiResponse(response, 'Unable to delete product');
    products.splice(0, products.length, ...products.filter((item) => String(item.id) !== String(id)));
    renderDashboardProducts();
    showToast('Product deleted');
  } catch (error) {
    showToast(error.message || 'Unable to delete product');
  }
}

function openModal(id) {
  const modal = byId(id);
  if (!modal) return;
  modal.hidden = false;
  modal.classList.add('open');
  modal.setAttribute('aria-hidden', 'false');
  document.body.style.overflow = 'hidden';
}

function closeModal(id) {
  const modal = byId(id);
  if (!modal) return;
  modal.hidden = true;
  modal.classList.remove('open');
  modal.setAttribute('aria-hidden', 'true');
  if (id === 'account-modal') { byId('auth-form')?.reset(); setAuthMode('login'); setPasswordVisible(false); }
  if (document.querySelector('.snap-overlay:not([hidden]), .modal-backdrop:not([hidden])') === null) {
    document.body.style.overflow = '';
  }
}


let selectedSize = '';
let selectedColor = '';
function renderOptions(product) {
  const box = byId('detail-options');
  if (!box) return;
  selectedSize = product.sizes?.length === 1 ? product.sizes[0] : '';
  selectedColor = product.colors?.length === 1 ? product.colors[0] : '';
  box.replaceChildren();
  [['SIZE', product.sizes, 'size'], ['COLOUR', product.colors, 'color']].forEach(([label, values, kind]) => {
    if (!Array.isArray(values) || !values.length) return;
    const group = document.createElement('div');
    group.className = 'opt-group';
    const title = document.createElement('span');
    title.textContent = label;
    const chips = document.createElement('div');
    chips.className = 'opt-chips';
    values.forEach((value) => {
      const chip = document.createElement('button');
      chip.type = 'button';
      chip.className = 'opt-chip';
      chip.textContent = value;
      chip.classList.toggle('is-selected', (kind === 'size' ? selectedSize : selectedColor) === value);
      chip.addEventListener('click', () => {
        if (kind === 'size') selectedSize = value; else selectedColor = value;
        chips.querySelectorAll('.opt-chip').forEach((c) => c.classList.toggle('is-selected', c === chip));
      });
      chips.appendChild(chip);
    });
    group.append(title, chips);
    box.appendChild(group);
  });
}

function openProduct(id) {
  currentProduct = storefrontProducts.find(
    (product) => String(product.id) === String(id)
  );

  if (!currentProduct) return;

  const image = byId('detail-image');
  image.replaceChildren(makeImage(currentProduct));

  byId('detail-name').textContent = currentProduct.name || 'Product';
  byId('detail-description').textContent = currentProduct.description || '';
  byId('detail-price').textContent = money(currentProduct.price);
  byId('detail-stock').textContent =
    `Available quantity: ${Number(currentProduct.quantity || 0)}`;

  byId('detail-add').disabled =
    Number(currentProduct.quantity || 0) <= 0;

  renderOptions(currentProduct);
  openModal('product-modal');
}



function addToCart(id, size = '', color = '') {
  const product = storefrontProducts.find((item) => String(item.id) === String(id));
  if (!product) return;
  const key = `${product.id}|${size}|${color}`;
  const inBag = cart.filter((item) => String(item.id) === String(product.id)).reduce((sum, item) => sum + item.quantity, 0);
  if (inBag >= Number(product.quantity || 0)) { showToast('No more stock is available for this item'); return; }
  const existing = cart.find((item) => item.key === key);
  if (existing) existing.quantity += 1;
  else cart.push({ ...product, key, size, color, quantity: 1 });
  renderCart();
  showToast(`${product.name} added to your bag`);
}


function changeQuantity(key, delta) {
  const item = cart.find((entry) => entry.key === key);
  if (!item) return;
  const next = item.quantity + delta;
  if (next <= 0) {
    cart = cart.filter((entry) => entry.key !== key);
  } else {
    const product = storefrontProducts.find((candidate) => String(candidate.id) === String(item.id));
    const others = cart.filter((entry) => entry.key !== key && String(entry.id) === String(item.id)).reduce((sum, entry) => sum + entry.quantity, 0);
    const available = Number(product?.quantity ?? item.quantity);
    if (others + next > available) { showToast('No more stock is available for this item'); return; }
    item.quantity = next;
  }
  renderCart();
}

function renderCart() {
  const container = byId('cart-items');
  if (!container) return;
  const count = cart.reduce((sum, item) => sum + item.quantity, 0);
  const total = cart.reduce((sum, item) => sum + Number(item.price || 0) * item.quantity, 0);
  const badge = byId('cart-count');
  const changed = badge.textContent !== String(count);
  badge.textContent = String(count);
  if (changed) { badge.classList.remove('bump'); void badge.offsetWidth; badge.classList.add('bump'); }
  byId('subtotal').textContent = money(total);
  try { sessionStorage.setItem('noorCart', JSON.stringify(cart)); } catch {}

  if (!cart.length) {
    container.innerHTML = '<p class="snap-empty">Your bag is empty. Explore the collection to add something.</p>';
    return;
  }

  container.replaceChildren();
  cart.forEach((item) => {
    const row = document.createElement('article');
    row.className = 'snap-cart-item';
    const thumb = document.createElement('div');
    thumb.className = 'snap-cart-thumb';
    thumb.appendChild(makeImage(item));
    const info = document.createElement('div');
    const title = document.createElement('h3');
    title.textContent = item.name || 'Product';
    const price = document.createElement('p');
    price.textContent = money(item.price);
    const qty = document.createElement('div');
    qty.className = 'snap-qty';
    const minus = document.createElement('button');
    minus.type = 'button'; minus.dataset.quantity = item.key; minus.dataset.delta = '-1'; minus.textContent = '−';
    const number = document.createElement('span'); number.textContent = String(item.quantity);
    const plus = document.createElement('button');
    plus.type = 'button'; plus.dataset.quantity = item.key; plus.dataset.delta = '1'; plus.textContent = '+';
    qty.append(minus, number, plus);
    info.append(title, price);
    const variant = [item.size, item.color].filter(Boolean).join(' · ');
    if (variant) { const v = document.createElement('p'); v.className = 'snap-variant'; v.textContent = variant; info.append(v); }
    info.append(qty);
    const remove = document.createElement('button');
    remove.type = 'button'; remove.className = 'snap-remove'; remove.dataset.remove = item.key; remove.setAttribute('aria-label', `Remove ${item.name}`); remove.textContent = '×';
    row.append(thumb, info, remove);
    container.appendChild(row);
  });
}

function showToast(message) {
  const toast = byId('toast');
  if (!toast) return;
  toast.textContent = message;
  toast.classList.add('show');
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => toast.classList.remove('show'), 2400);
}

function setAuthMode(mode) {
  authMode = mode;
  document.querySelectorAll('[data-auth-tab]').forEach((button) => {
    const active = button.dataset.authTab === mode;
    button.classList.toggle('active', active);
    button.setAttribute('aria-pressed', String(active));
  });
  const submit = document.querySelector('.account-submit');
  if (submit) submit.innerHTML = `${mode === 'login' ? 'LOGIN' : 'CREATE ACCOUNT'} <span>↗</span>`;
  const password = byId('auth-password');
  if (password) {
    password.autocomplete = mode === 'login' ? 'current-password' : 'new-password';
    password.minLength = mode === 'register' ? 8 : 0;
  }
  const status = byId('account-status');
  if (status) { status.textContent = ''; status.className = 'snap-status'; }
}

function setPasswordVisible(visible) {
  const input = byId('auth-password');
  const button = byId('password-toggle');
  if (!input || !button) return;
  input.type = visible ? 'text' : 'password';
  button.setAttribute('aria-pressed', String(visible));
  button.setAttribute('aria-label', visible ? 'Hide password' : 'Show password');
  button.classList.toggle('is-visible', visible);
}

function savedStore() {
  try { return JSON.parse(localStorage.getItem('snapstoreStore') || 'null'); } catch { return null; }
}

function updateAccountButton() {
  if (!accountLauncher) return;
  const loggedIn = Boolean(localStorage.getItem('snapstoreToken'));
  let email = '';
  try { email = JSON.parse(localStorage.getItem('snapstoreAccount') || 'null')?.email || ''; } catch {}
  accountLauncher.textContent = loggedIn ? (email || 'My account') : 'Seller account';
  accountLauncher.title = loggedIn ? 'Open your SnapStore account' : '';
}

function restoreStoreSetup() {
  const store = savedStore();
  if (!store) return;
  const name = byId('setup-store-name');
  const slug = byId('setup-store-slug');
  const live = byId('view-live-store');
  if (name && !name.value) name.value = store.name || '';
  if (slug && !slug.value) slug.value = store.slug || '';
  if (live && store.slug) { live.href = `/store/${encodeURIComponent(store.slug)}`; live.hidden = false; }
}

let authMode = 'login';
const accountLauncher = byId('account-launcher');
const accountModal = byId('account-modal');
const authForm = byId('auth-form');
const authStatus = byId('account-status');

if (accountLauncher) accountLauncher.addEventListener('click', () => {
  if (localStorage.getItem('snapstoreToken')) {
    if (isPublicStore) window.location.href = '/';
    else showDashboard();
  } else openModal('account-modal');
});

document.addEventListener('click', (event) => {
  const target = event.target;
  const dashboardTab = target.closest('[data-dashboard-tab]');
  if (dashboardTab) setDashboardTab(dashboardTab.dataset.dashboardTab);
  const closeAccount = target.closest('[data-close-account]');
  if (closeAccount) closeModal('account-modal');
  if (target.closest('[data-close-cart]')) closeModal('cart-modal');
  if (target.closest('[data-close-order]')) closeModal('order-modal');
  if (target === byId('order-modal')) closeModal('order-modal');
  if (target.closest('[data-close-product]')) closeModal('product-modal');
  if (target === accountModal) closeModal('account-modal');
  if (target === byId('cart-modal')) closeModal('cart-modal');
  if (target === byId('product-modal')) closeModal('product-modal');

  const productButton = target.closest('[data-product]');
  if (productButton) openProduct(productButton.dataset.product);
  const addButton = target.closest('[data-add]');
  if (addButton) {
    const p = storefrontProducts.find((item) => String(item.id) === String(addButton.dataset.add));
    if (p && (p.sizes?.length || p.colors?.length)) { openProduct(p.id); showToast('Choose your options, then add to bag'); }
    else addToCart(addButton.dataset.add);
  }
  const quantityButton = target.closest('[data-quantity]');
  if (quantityButton) changeQuantity(quantityButton.dataset.quantity, Number(quantityButton.dataset.delta));
  const removeButton = target.closest('[data-remove]');
  if (removeButton) {
    cart = cart.filter((item) => item.key !== removeButton.dataset.remove);
    renderCart();
  }
  const authTab = target.closest('[data-auth-tab]');
  if (authTab) setAuthMode(authTab.dataset.authTab);
  const deleteButton = target.closest('[data-delete-product]');
  if (deleteButton) deleteSellerProduct(deleteButton.dataset.deleteProduct);
  const editButton = target.closest('[data-edit-product]');
  if (editButton) startEditProduct(editButton.dataset.editProduct);
});


const sellerProductForm = byId('seller-product-form');
const storeSetupForm = byId('store-setup-form');
if (storeSetupForm) {
  storeSetupForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    const token = localStorage.getItem('snapstoreToken');
    const status = byId('store-setup-status');
    const submit = byId('store-setup-submit');
    const viewLive = byId('view-live-store');

    if (!token) {
      if (status) { status.className = 'dashboard-status error'; status.textContent = 'Session expired. Please log in again.'; }
      return;
    }

    const storeName = byId('setup-store-name').value.trim();
    const storeSlug = byId('setup-store-slug').value.trim().toLowerCase();
    if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(storeSlug)) {
      if (status) { status.className = 'dashboard-status error'; status.textContent = 'Use lowercase letters, numbers and single hyphens only, e.g. noor-deal.'; }
      return;
    }

    submit.disabled = true;
    submit.textContent = 'SAVING STOREFRONT...';
    if (status) { status.className = 'dashboard-status'; status.textContent = 'Saving store details...'; }

    try {
      const response = await fetch('/api/store/setup', {
        method: 'POST',
        headers: {
          'Authorization': `Bearer ${token}`,
          'Content-Type': 'application/json'
        },
        body: JSON.stringify({ storeName, storeSlug })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.message || 'Unable to save store setup');

      if (status) {
        status.className = 'dashboard-status success';
        status.textContent = result.message || 'Storefront saved successfully.';
      }
      if (viewLive && result.store?.url) {
        viewLive.href = result.store.url;
        viewLive.hidden = false;
      }
      localStorage.setItem('snapstoreStore', JSON.stringify({ name: storeName, slug: result.store?.slug || storeSlug }));
      showToast('Storefront saved successfully');
    } catch (error) {
      if (status) {
        status.className = 'dashboard-status error';
        status.textContent = error.message || 'Unable to save storefront';
      }
    } finally {
      submit.disabled = false;
      submit.textContent = 'SAVE STOREFRONT ↗';
    }
  });
}

if (sellerProductForm) {
  sellerProductForm.addEventListener('submit', createSellerProduct);
}

byId('seller-product-cancel')?.addEventListener('click', () => {
  resetProductForm();
  byId('seller-product-form')?.reset();
  const status = byId('seller-product-status');
  if (status) {
    status.textContent = '';
    status.className = 'dashboard-status';
  }
  const preview = byId('seller-image-preview');
  if (preview) preview.textContent = 'No image selected.';
  setDashboardTab('products');
});

byId('seller-product-image')?.addEventListener('change', (event) => {
  const preview = byId('seller-image-preview');
  const file = event.target.files?.[0];
  if (!preview) return;

  if (!file) {
    preview.textContent = 'No image selected.';
    return;
  }
  if (file.size > 5 * 1024 * 1024) {
    preview.textContent = 'This image is larger than 5 MB. Choose a smaller image.';
    event.target.value = '';
    return;
  }
  preview.textContent = `${file.name} selected (${(file.size / 1024 / 1024).toFixed(2)} MB).`;
});

byId('dashboard-storefront')?.addEventListener('click', () => {
  const store = savedStore();
  if (store?.slug) {
    window.location.href = `/store/${encodeURIComponent(store.slug)}`;
  } else {
    showToast('Save your store name and URL first.');
    setDashboardTab('store-setup');
  }
});

byId('dashboard-logout')?.addEventListener('click', () => {
  const token = localStorage.getItem('snapstoreToken');
  if (token) fetch('/api/auth/logout', { method: 'POST', headers: { Authorization: `Bearer ${token}` } }).catch(() => {});
  localStorage.removeItem('snapstoreToken');
  localStorage.removeItem('snapstoreAccount');
  products.splice(0, products.length);
  renderDashboardProducts();
  showStorefront();
  updateAccountButton();
  localStorage.removeItem('snapstoreStore');
  ['seller-product-form', 'store-setup-form', 'auth-form'].forEach((id) => byId(id)?.reset());
  const live = byId('view-live-store');
  if (live) live.hidden = true;
  showToast('You have signed out.');
});

byId('cart-launcher')?.addEventListener('click', () => {
  renderCart();
  openModal('cart-modal');
});

byId('search-input')?.addEventListener('input', (event) => {
  activeQuery = event.target.value || '';
  renderProducts();
});

byId('detail-add')?.addEventListener('click', () => {
  if (!currentProduct) return;
  if (currentProduct.sizes?.length && !selectedSize) { showToast('Please choose a size'); return; }
  if (currentProduct.colors?.length && !selectedColor) { showToast('Please choose a colour'); return; }
  addToCart(currentProduct.id, selectedSize, selectedColor);
  closeModal('product-modal');
});

byId('checkout-button')?.addEventListener('click', () => {
  if (!cart.length) { showToast('Your bag is empty'); return; }
  if (!isPublicStore) { showToast('Orders are placed from the store page.'); return; }
  byId('order-form-view').hidden = false;
  byId('order-done-view').hidden = true;
  closeModal('cart-modal');
  openModal('order-modal');
});

byId('order-form')?.addEventListener('submit', async (event) => {
  event.preventDefault();
  const slug = decodeURIComponent(window.location.pathname.split('/')[2] || '');
  const status = byId('order-status');
  const submit = byId('order-submit');
  submit.disabled = true;
  status.textContent = 'Placing your order…';
  try {
    const response = await fetch(`/api/public/orders/${encodeURIComponent(slug)}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: byId('order-name').value,
        phone: byId('order-phone').value,
        address: byId('order-address').value,
        note: byId('order-note').value,
        items: cart.map((item) => ({ productId: item.id, quantity: item.quantity, size: item.size || '', color: item.color || '' }))
      })
    });
    let result = {};
    try { result = await response.json(); } catch {}
    if (!response.ok) throw new Error(result.message || 'Unable to place your order');
    cart = [];
    renderCart();
    byId('order-form').reset();
    status.textContent = '';
    const pay = result.payment || {};
    byId('order-code').textContent = result.orderCode;
    byId('order-pay-text').textContent = pay.etransferEmail
      ? `Please send ${money(result.total)} by Interac e-Transfer to ${pay.etransferEmail} and write ${result.orderCode} in the message. ${pay.instructions || ''}`.trim()
      : `Your total is ${money(result.total)}. The seller will contact you with payment details. Keep your order number.`;
    byId('order-form-view').hidden = true;
    byId('order-done-view').hidden = false;
  } catch (error) {
    status.textContent = error.message || 'Unable to place your order';
  } finally {
    submit.disabled = false;
  }
});

if (authForm) {
  authForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    const email = byId('auth-email').value.trim();
    const password = byId('auth-password').value;
    const submit = document.querySelector('.account-submit');
    submit.disabled = true;
    submit.textContent = 'PLEASE WAIT...';
    authStatus.textContent = '';
    authStatus.className = 'snap-status';

    try {
      const response = await fetch(`/api/auth/${authMode}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password })
      });
      let result = {};
      try { result = await response.json(); }
      catch { throw new Error(`The server sent an unexpected reply (${response.status}). Check that your API is running at this address.`); }
      if (!response.ok) throw new Error(result.message || `Account request failed (${response.status})`);

      const token = result.token || result.account?.token || result.data?.token;

if (!token) {
    throw new Error('The server did not return an authentication token');
}

localStorage.setItem('snapstoreToken', token);
      localStorage.setItem('snapstoreAccount', JSON.stringify({ email }));
      authForm.reset();
      setPasswordVisible(false);
      updateAccountButton();
      authStatus.className = 'snap-status success';
      authStatus.textContent = result.message || 'Authentication successful.';
      await loadProducts();
      if (!localStorage.getItem('snapstoreToken')) {
        throw new Error('Login worked, but the server rejected the token on the next request. Check your JWT secret and Authorization header handling.');
      }
      showDashboard();
      setTimeout(() => closeModal('account-modal'), 700);
    } catch (error) {
      authStatus.className = 'snap-status error';
      authStatus.textContent = error instanceof TypeError
        ? 'Cannot reach the server. Check your connection and that the API is running.'
        : (error.message || 'Unable to authenticate');
    } finally {
      submit.disabled = false;
      submit.innerHTML = `${authMode === 'login' ? 'LOGIN' : 'CREATE ACCOUNT'} <span>↗</span>`;
    }
  });
}

// Restore the seller session and refresh the seller's catalogue preview.

// Decide which experience to load based on the URL.
const pathParts = window.location.pathname.split('/').filter(Boolean);
const isPublicStore = pathParts[0] === 'store' && Boolean(pathParts[1]);

if (isPublicStore) {
  // Buyer: load the public storefront without requiring login.
  showStorefront();
  loadPublicProducts();
} else if (localStorage.getItem('snapstoreToken')) {
  // Seller: restore the authenticated dashboard.
  updateAccountButton();
  showDashboard();
  loadProducts();
} else {
  // Visitor on the root page.
  showStorefront();
}

renderProducts();
renderCart();

document.addEventListener('keydown', (event) => {
  if (event.key !== 'Escape') return;
  ['account-modal', 'cart-modal', 'product-modal', 'order-modal'].forEach(closeModal);
});

// Scroll-reveal animation
(function initReveal() {
  const targets = document.querySelectorAll('.section-intro, .category-tile, .category-links, .search-box, .brand-note > *');
  if (!('IntersectionObserver' in window) || !targets.length) return;
  document.documentElement.classList.add('js-reveal');
  const observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) { entry.target.classList.add('in'); observer.unobserve(entry.target); }
    });
  }, { threshold: 0.12, rootMargin: '0px 0px -40px 0px' });
  targets.forEach((el) => { el.classList.add('reveal'); observer.observe(el); });
})();

// Logo = home
document.querySelectorAll('.wordmark, .footer-wordmark').forEach((link) => {
  link.addEventListener('click', (event) => {
    event.preventDefault();
    const dashboard = byId('seller-dashboard');
    if (dashboard && !dashboard.hidden) {
      const store = savedStore();
      if (store?.slug) { window.location.href = `/store/${encodeURIComponent(store.slug)}`; return; }
      showStorefront();
    }
    window.scrollTo({ top: 0, behavior: 'smooth' });
  });
});
window.addEventListener('pageshow', () => byId('auth-form')?.reset());

// Snapchat contact: put the client's Snapchat username between the quotes.
const SNAPCHAT_USERNAME = 'noor-deals';
document.querySelectorAll('[data-snap-link]').forEach((link) => {
  if (SNAPCHAT_USERNAME) {
    link.href = `https://www.snapchat.com/add/${encodeURIComponent(SNAPCHAT_USERNAME)}`;
    link.target = '_blank';
    link.rel = 'noopener noreferrer';
  } else {
    link.addEventListener('click', (event) => {
      event.preventDefault();
      showToast('Snapchat contact is not set up yet.');
    });
  }
});

document.querySelectorAll('.desktop-nav a').forEach((link) => {
  link.addEventListener('click', (event) => {
    const dashboard = byId('seller-dashboard');
    if (!dashboard || dashboard.hidden) return;
    event.preventDefault();
    const store = savedStore();
    const hash = link.getAttribute('href');
    if (store?.slug) { window.location.href = `/store/${encodeURIComponent(store.slug)}${hash}`; return; }
    showStorefront();
    document.querySelector(hash)?.scrollIntoView({ behavior: 'smooth' });
  });
});

byId('password-toggle')?.addEventListener('click', () => setPasswordVisible(byId('auth-password').type === 'password'));

// ---------- Seller orders + payment settings ----------
const ORDER_STATUS = { WAITING_PAYMENT: 'Waiting for payment', PAID: 'Paid', DELIVERED: 'Delivered', CANCELLED: 'Cancelled' };

function sellerHeaders() {
  return { Authorization: `Bearer ${localStorage.getItem('snapstoreToken')}`, 'Content-Type': 'application/json' };
}

async function loadOrders() {
  try {
    const response = await fetch('/api/orders', { headers: sellerHeaders() });
    const result = await response.json();
    if (!response.ok) throw new Error(result.message || 'Unable to load orders');
    renderOrders(result.orders || []);
  } catch (error) { showToast(error.message || 'Unable to load orders'); }
}

function renderOrders(list) {
  const box = byId('orders-list');
  if (!box) return;
  box.replaceChildren();
  if (!list.length) {
    const empty = document.createElement('p');
    empty.className = 'dashboard-muted';
    empty.textContent = 'No orders yet.';
    box.append(empty);
    return;
  }
  list.forEach((order) => {
    const card = document.createElement('div');
    card.className = 'order-card';
    const head = document.createElement('div');
    head.className = 'order-head';
    const title = document.createElement('strong');
    title.textContent = `${order.orderCode} · ${money(order.total)}`;
    const select = document.createElement('select');
    Object.entries(ORDER_STATUS).forEach(([value, label]) => {
      const option = document.createElement('option');
      option.value = value;
      option.textContent = label;
      option.selected = value === order.status;
      select.append(option);
    });
    select.disabled = order.status === 'CANCELLED';
    select.addEventListener('change', () => setOrderStatus(order, select));
    head.append(title, select);
    const who = document.createElement('p');
    who.textContent = `${order.customerName} · ${order.phone} · ${order.address}`;
    const items = document.createElement('p');
    items.textContent = (order.items || []).map((i) => `${i.quantity} × ${i.name}${i.size ? ' / ' + i.size : ''}${i.color ? ' / ' + i.color : ''}`).join(', ');
    card.append(head, who, items);
    if (order.note) { const note = document.createElement('p'); note.textContent = `Note: ${order.note}`; card.append(note); }
    const when = document.createElement('small');
    when.textContent = new Date(order.createdAt).toLocaleString();
    card.append(when);
    box.append(card);
  });
}

async function setOrderStatus(order, select) {
  if (select.value === 'CANCELLED' && !window.confirm('Cancel this order? The items go back into stock and this cannot be undone.')) {
    select.value = order.status;
    return;
  }
  try {
    const response = await fetch(`/api/orders/${encodeURIComponent(order.id)}`, { method: 'PUT', headers: sellerHeaders(), body: JSON.stringify({ status: select.value }) });
    const result = await response.json();
    if (!response.ok) throw new Error(result.message || 'Unable to update order');
    showToast('Order updated');
  } catch (error) { showToast(error.message || 'Unable to update order'); }
  loadOrders();
}

async function loadPaymentSettings() {
  try {
    const response = await fetch('/api/payment-settings', { headers: sellerHeaders() });
    const result = await response.json();
    if (!response.ok) return;
    byId('pay-email').value = result.etransferEmail || '';
    byId('pay-notes').value = result.instructions || '';
  } catch {}
}

byId('payment-form')?.addEventListener('submit', async (event) => {
  event.preventDefault();
  const status = byId('payment-status');
  try {
    const response = await fetch('/api/payment-settings', { method: 'PUT', headers: sellerHeaders(), body: JSON.stringify({ etransferEmail: byId('pay-email').value, instructions: byId('pay-notes').value }) });
    const result = await response.json();
    if (!response.ok) throw new Error(result.message || 'Unable to save');
    status.className = 'dashboard-status success';
    status.textContent = 'Payment details saved.';
  } catch (error) {
    status.className = 'dashboard-status error';
    status.textContent = error.message || 'Unable to save';
  }
});

// Shrinks big phone photos (max 1400 px, JPEG) so they upload fast and fit in the free database.
async function shrinkImage(file) {
  if (!file.type.startsWith('image/') || file.type === 'image/gif') return file;
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, 1400 / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    const context = canvas.getContext('2d');
    context.fillStyle = '#ffffff';
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.82));
    return blob && blob.size < file.size ? blob : file;
  } catch { return file; }
}