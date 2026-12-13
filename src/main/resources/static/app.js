const DEFAULT_LOCATION = { latitude: 27.7172, longitude: 85.3240 };
const COLORS = ["#e8e5d8", "#e7ebe1", "#efe4d9", "#e4e9e3", "#eee6d8", "#e2e8e4", "#e9e5db", "#e7e2de"];
const state = {
  category: "All",
  latitude: DEFAULT_LOCATION.latitude,
  longitude: DEFAULT_LOCATION.longitude,
  radius: 15,
  account: null,
  mine: false,
  saved: new Set(JSON.parse(localStorage.getItem("gharghar-saved") || "[]")),
  requestId: 0
};
const grid = document.querySelector("#product-grid");
const emptyState = document.querySelector("#empty-state");
const count = document.querySelector("#result-count");
const dialog = document.querySelector("#sell-dialog");
const sellForm = document.querySelector("#sell-form");
const authDialog = document.querySelector("#auth-dialog");
const authForm = document.querySelector("#auth-form");
const toast = document.querySelector("#toast");
let toastTimer;
let authMode = "login";

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, char => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);
}

function formatPrice(price) {
  return `रु ${Number(price).toLocaleString("en-IN")}`;
}

async function loadProducts() {
  const requestId = ++state.requestId;
  const params = new URLSearchParams({ radius: state.radius, lat: state.latitude, lon: state.longitude });
  const search = document.querySelector("#search-input").value.trim();
  const maxPrice = document.querySelector("#price-select").value;
  if (search) params.set("q", search);
  if (state.category !== "All") params.set("category", state.category);
  if (maxPrice) params.set("maxPrice", maxPrice);
  count.textContent = "Finding lovely things nearby…";
  try {
    const url = state.mine ? "/api/products/mine" : `/api/products?${params}`;
    const response = await fetch(url);
    if (!response.ok) throw new Error("We couldn't load the neighborhood listings.");
    const products = await response.json();
    if (requestId !== state.requestId) return;
    renderProducts(products);
  } catch (error) {
    if (requestId !== state.requestId) return;
    count.textContent = error.message || "Listings are unavailable right now.";
    grid.innerHTML = "";
    emptyState.hidden = false;
    emptyState.querySelector("h3").textContent = "We couldn’t load listings";
    emptyState.querySelector("p").textContent = "Please check your connection and try again.";
  }
}

function renderProducts(products) {
  count.textContent = state.mine ? `${products.length} of your listings`
    : `${products.length} ${products.length === 1 ? "product" : "products"} within ${state.radius} km`;
  emptyState.hidden = products.length > 0;
  emptyState.querySelector("h3").textContent = state.mine ? "No products listed yet" : "No finds just yet";
  emptyState.querySelector("p").textContent = state.mine
    ? "Add your first product and share it with nearby buyers."
    : "Try widening your search or be the first neighbor to list something.";
  grid.innerHTML = products.map((product, index) => {
    const image = typeof product.imageUrl === "string" && product.imageUrl.startsWith("/api/uploads/")
      ? `<img class="product-image" src="${escapeHtml(product.imageUrl)}" alt="${escapeHtml(product.title)}" loading="lazy">`
      : `<span class="product-emoji" aria-hidden="true">${escapeHtml(product.imageUrl || "✨")}</span>`;
    const distance = product.distanceKm == null ? "" : ` · ${Number(product.distanceKm).toFixed(1)} km away`;
    const bestBefore = product.bestBefore ? `<span class="stock-date">Best before ${escapeHtml(product.bestBefore)}</span>` : "";
    const action = state.account?.role === "SELLER" && state.account.id === product.sellerId
      ? `<span class="contact-link own-listing">Your listing</span>`
      : `<button class="contact-link contact-button" type="button" data-contact="${product.id}">Contact seller ↗</button>`;
    return `<article class="product-card">
      <div class="product-visual" style="--card-bg:${COLORS[index % COLORS.length]}">
        ${image}<span class="product-badge">${escapeHtml(product.category)}</span>
        <button class="favorite-button ${state.saved.has(product.id) ? "saved" : ""}" type="button" data-save="${product.id}" aria-label="${state.saved.has(product.id) ? "Remove from" : "Add to"} saved items">${state.saved.has(product.id) ? "♥" : "♡"}</button>
      </div>
      <div class="product-info">
        <div class="product-title-row"><h3 class="product-title">${escapeHtml(product.title)}</h3><span class="product-price">${formatPrice(product.price)}<small> / ${escapeHtml(product.unit)}</small></span></div>
        <p class="product-quantity">${escapeHtml(product.quantity)} ${escapeHtml(product.unit)} available</p>
        <p class="product-place"><span aria-hidden="true">⌖</span> ${escapeHtml(product.neighborhood)}${escapeHtml(distance)}</p>
        ${bestBefore}
        <div class="seller-row"><span class="seller-name"><span class="seller-avatar">${escapeHtml((product.sellerName || "?").trim().charAt(0).toUpperCase())}</span>${escapeHtml(product.sellerName)}</span>${action}</div>
      </div>
    </article>`;
  }).join("");
}

function showToast(message) {
  toast.textContent = message;
  toast.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove("show"), 2800);
}

function useCurrentLocation(onSuccess) {
  if (!navigator.geolocation) {
    showToast("Location is not available in this browser.");
    return;
  }
  showToast("Finding your location…");
  navigator.geolocation.getCurrentPosition(position => {
    onSuccess(position.coords.latitude, position.coords.longitude);
    toast.classList.remove("show");
  }, () => showToast("Location access was unavailable. Using Kathmandu Valley."), { enableHighAccuracy: false, timeout: 8000, maximumAge: 300000 });
}

function openDialog() {
  dialog.showModal();
  document.querySelector("#form-error").hidden = true;
}

function openAuth(mode = "login", preferredRole = "BUYER") {
  setAuthMode(mode);
  const buyerOption = authForm.querySelector('input[name="role"][value="BUYER"]');
  buyerOption.checked = preferredRole === "BUYER";
  authDialog.showModal();
  document.querySelector("#auth-error").hidden = true;
}

function setAuthMode(mode) {
  authMode = mode;
  document.querySelectorAll(".auth-tab").forEach(tab => tab.classList.toggle("active", tab.dataset.mode === mode));
  document.querySelectorAll(".register-only").forEach(element => {
    element.hidden = mode !== "register";
    element.querySelectorAll("input").forEach(input => {
      input.required = mode === "register" && input.name !== "latitude" && input.name !== "longitude"
        && input.type !== "radio";
    });
  });
  const password = authForm.elements.password;
  password.autocomplete = mode === "login" ? "current-password" : "new-password";
  document.querySelector("#auth-submit").textContent = mode === "login" ? "Sign in" : "Create account";
  document.querySelector("#auth-title").innerHTML = mode === "login"
    ? 'A market for <span class="serif-accent">neighbors.</span>'
    : 'Join your <span class="serif-accent">neighborhood.</span>';
}

function updateAccountUI() {
  const signedIn = Boolean(state.account);
  const seller = state.account?.role === "SELLER";
  document.querySelector("#open-auth").hidden = signedIn;
  document.querySelector("#account-greeting").hidden = !signedIn;
  document.querySelector("#account-greeting").textContent = signedIn
    ? `Hi, ${state.account.name.split(" ")[0]}` : "";
  document.querySelector("#sign-out").hidden = !signedIn;
  document.querySelector("#open-sell").hidden = !seller;
  document.querySelector("#my-listings").hidden = !seller;
  document.querySelector("#banner-sell").hidden = !seller;
  document.querySelector("#empty-sell").hidden = !seller;
  if (!seller && state.mine) state.mine = false;
  document.querySelector("#my-listings").textContent = state.mine ? "Browse all" : "My listings";
  loadProducts();
}

async function restoreSession() {
  try {
    const response = await fetch("/api/auth/me");
    if (response.ok) {
      state.account = await response.json();
      state.latitude = state.account.latitude;
      state.longitude = state.account.longitude;
      document.querySelector("#location-label").textContent = state.account.neighborhood;
    }
  } catch {
    showToast("Could not check your sign-in status.");
  }
  updateAccountUI();
}

document.querySelector("#open-sell").addEventListener("click", openDialog);
document.querySelector("#banner-sell").addEventListener("click", openDialog);
document.querySelector("#empty-sell").addEventListener("click", openDialog);
document.querySelector("#close-dialog").addEventListener("click", () => dialog.close());
dialog.addEventListener("click", event => {
  if (event.target === dialog) dialog.close();
});
document.querySelector("#open-auth").addEventListener("click", () => openAuth());
document.querySelector("#close-auth").addEventListener("click", () => authDialog.close());
authDialog.addEventListener("click", event => {
  if (event.target === authDialog) authDialog.close();
});
document.querySelectorAll(".auth-tab").forEach(tab => tab.addEventListener("click", () => setAuthMode(tab.dataset.mode)));
document.querySelector("#sign-out").addEventListener("click", async () => {
  await fetch("/api/auth/logout", { method: "POST" });
  state.account = null;
  state.mine = false;
  updateAccountUI();
  showToast("You’ve signed out.");
});
document.querySelector("#my-listings").addEventListener("click", () => {
  state.mine = !state.mine;
  document.querySelector("#my-listings").textContent = state.mine ? "Browse all" : "My listings";
  loadProducts();
});
document.querySelector("#location-button").addEventListener("click", () => useCurrentLocation((latitude, longitude) => {
  state.latitude = latitude;
  state.longitude = longitude;
  document.querySelector("#location-label").textContent = "Near me";
  loadProducts();
}));
document.querySelector("#auth-location").addEventListener("click", () => useCurrentLocation((latitude, longitude) => {
  authForm.elements.latitude.value = latitude;
  authForm.elements.longitude.value = longitude;
  showToast("Approximate location added.");
}));
document.querySelector("#radius-select").addEventListener("change", event => {
  state.radius = Number(event.target.value);
  loadProducts();
});
document.querySelector("#price-select").addEventListener("change", loadProducts);
document.querySelector("#category-row").addEventListener("click", event => {
  const button = event.target.closest("[data-category]");
  if (!button) return;
  document.querySelectorAll(".category-chip").forEach(chip => chip.classList.toggle("active", chip === button));
  state.category = button.dataset.category;
  loadProducts();
});
document.querySelector("#search-input").addEventListener("input", debounce(loadProducts, 220));
document.addEventListener("keydown", event => {
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
    event.preventDefault();
    document.querySelector("#search-input").focus();
  }
});
grid.addEventListener("click", async event => {
  const saveButton = event.target.closest("[data-save]");
  if (saveButton) {
    const id = Number(saveButton.dataset.save);
    if (state.saved.has(id)) state.saved.delete(id);
    else state.saved.add(id);
    localStorage.setItem("gharghar-saved", JSON.stringify([...state.saved]));
    saveButton.classList.toggle("saved", state.saved.has(id));
    saveButton.textContent = state.saved.has(id) ? "♥" : "♡";
    saveButton.setAttribute("aria-label", `${state.saved.has(id) ? "Remove from" : "Add to"} saved items`);
    return;
  }
  const contactButton = event.target.closest("[data-contact]");
  if (!contactButton) return;
  if (!state.account) {
    openAuth("login", "BUYER");
    showToast("Sign in as a buyer to contact the seller.");
    return;
  }
  if (state.account.role !== "BUYER") {
    showToast("Buyer accounts can contact sellers. Sign in with a buyer account.");
    return;
  }
  contactButton.disabled = true;
  try {
    const response = await fetch(`/api/products/${contactButton.dataset.contact}/contact`);
    const result = await response.json();
    if (!response.ok) throw new Error(result.message || "Could not get seller contact details.");
    window.location.href = `tel:${String(result.phone).replace(/[^\d+]/g, "")}`;
  } catch (error) {
    showToast(error.message);
    contactButton.disabled = false;
  }
});

authForm.addEventListener("submit", async event => {
  event.preventDefault();
  const error = document.querySelector("#auth-error");
  error.hidden = true;
  const values = Object.fromEntries(new FormData(authForm).entries());
  const endpoint = authMode === "login" ? "/api/auth/login" : "/api/auth/register";
  if (authMode === "register") {
    values.latitude = Number(values.latitude);
    values.longitude = Number(values.longitude);
  }
  try {
    const response = await fetch(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(values)
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || "We couldn't sign you in.");
    state.account = result;
    state.latitude = result.latitude || state.latitude;
    state.longitude = result.longitude || state.longitude;
    state.mine = false;
    authDialog.close();
    authForm.reset();
    updateAccountUI();
    showToast(result.role === "SELLER" ? "Welcome! Your seller account is ready." : "Welcome! You're signed in as a buyer.");
  } catch (requestError) {
    error.textContent = requestError.message;
    error.hidden = false;
  }
});

sellForm.addEventListener("submit", async event => {
  event.preventDefault();
  const error = document.querySelector("#form-error");
  error.hidden = true;
  const submit = sellForm.querySelector('[type="submit"]');
  submit.disabled = true;
  try {
    const image = sellForm.elements.image.files[0];
    if (!image) throw new Error("Choose a photo for your product.");
    const uploadData = new FormData();
    uploadData.append("image", image);
    const uploadResponse = await fetch("/api/uploads", { method: "POST", body: uploadData });
    const uploaded = await uploadResponse.json();
    if (!uploadResponse.ok) throw new Error(uploaded.message || "We couldn't upload that photo.");
    const values = Object.fromEntries(new FormData(sellForm).entries());
    const product = {
      title: values.title,
      description: values.description,
      category: values.category,
      price: Number(values.price),
      quantity: Number(values.quantity),
      unit: values.unit,
      bestBefore: values.bestBefore || null,
      imageUrl: uploaded.imageUrl
    };
    const response = await fetch("/api/products", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(product)
    });
    const result = await response.json();
    if (!response.ok) throw new Error(result.message || "We couldn't publish this listing.");
    sellForm.reset();
    dialog.close();
    showToast("Your product is listed for nearby buyers!");
    loadProducts();
    document.querySelector("#discover").scrollIntoView({ behavior: "smooth" });
  } catch (requestError) {
    error.textContent = requestError.message || "We couldn't reach the marketplace. Please try again.";
    error.hidden = false;
  } finally {
    submit.disabled = false;
  }
});

function debounce(callback, wait) {
  let timeout;
  return (...args) => {
    clearTimeout(timeout);
    timeout = setTimeout(() => callback(...args), wait);
  };
}

restoreSession();
