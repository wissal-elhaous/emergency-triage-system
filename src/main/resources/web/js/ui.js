// Outils d'interface. Tout le contenu venant du serveur passe par textContent :
// aucune donnée n'est jamais interprétée comme du HTML (protection contre le XSS).
import { maintenant as horlogeServeur } from './horloge.js';

/** Crée un élément : h('button', { class: 'bouton', onclick: f }, 'Texte'). */
export function h(balise, attributs = {}, ...enfants) {
  const el = document.createElement(balise);
  for (const [cle, valeur] of Object.entries(attributs ?? {})) {
    if (valeur == null || valeur === false) continue;
    if (cle.startsWith('on') && typeof valeur === 'function') {
      el.addEventListener(cle.slice(2), valeur);
    } else if (cle === 'class') {
      el.className = valeur;
    } else if (cle === 'style') {
      for (const [p, v] of Object.entries(valeur)) el.style.setProperty(p, v);
    } else if (valeur === true) {
      el.setAttribute(cle, '');
    } else {
      el.setAttribute(cle, valeur);
    }
  }
  ajouter(el, enfants);
  return el;
}

function ajouter(el, enfants) {
  for (const e of enfants.flat(Infinity)) {
    if (e == null || e === false) continue;
    el.append(e instanceof Node ? e : document.createTextNode(String(e)));
  }
}

export function vider(el, ...enfants) {
  el.replaceChildren();
  ajouter(el, enfants);
}

// --- Formats -------------------------------------------------------------

const formatHeure = new Intl.DateTimeFormat('fr-FR', { hour: '2-digit', minute: '2-digit' });
const formatDateHeure = new Intl.DateTimeFormat('fr-FR', {
  day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
});

export const heure = (d) => (d ? formatHeure.format(d) : '');
export const dateHeure = (d) => (d ? formatDateHeure.format(d) : '');

/** 8 → « 8 min », 68 → « 1 h 08 ». */
export function duree(minutes) {
  const m = Math.max(0, Math.round(minutes));
  if (m < 60) return `${m} min`;
  if (m % 60 === 0) return `${m / 60} h`;
  return `${Math.floor(m / 60)} h ${String(m % 60).padStart(2, '0')}`;
}

export const aujourdHui = () => {
  const d = horlogeServeur();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};

// --- Annonces (messages temporaires) -------------------------------------

export function annoncer(texte, { erreur = false, niveau = null } = {}) {
  const zone = document.getElementById('annonces');
  const a = h('div', { class: `annonce${erreur ? ' erreur' : ''}${niveau ? ` niveau-${niveau}` : ''}` }, texte);
  zone.append(a);
  setTimeout(() => a.remove(), erreur ? 8000 : 5000);
}

export const annoncerErreur = (e) => annoncer(e.message || String(e), { erreur: true });

// --- Dialogue modal ------------------------------------------------------

/**
 * Ouvre un <dialog> natif (focus piégé, Échap pour fermer).
 * valider(formData) peut lever une erreur : elle s'affiche dans le dialogue, qui reste ouvert.
 */
export function dialogue({ titre, sousTitre, contenu, libelleValider, valider, large = false }) {
  const message = h('p', { class: 'message', role: 'alert', hidden: true });
  const boutonValider = h('button', { class: 'bouton principal', type: 'submit' }, libelleValider);
  // novalidate : les erreurs s'affichent dans le dialogue, en français, plutôt que dans la bulle du navigateur
  const formulaire = h('form', { method: 'dialog', novalidate: true },
    h('h2', { id: 'titre-dialogue' }, titre),
    sousTitre ? h('p', { class: 'sous-titre' }, sousTitre) : null,
    contenu,
    message,
    h('div', { class: 'pied' },
      h('button', { class: 'bouton', type: 'button', onclick: () => d.close() }, 'Annuler'),
      boutonValider));
  const d = h('dialog', { 'aria-labelledby': 'titre-dialogue', class: large ? 'large' : null }, formulaire);

  formulaire.addEventListener('submit', async (e) => {
    e.preventDefault();
    boutonValider.disabled = true;
    message.hidden = true;
    try {
      await valider(new FormData(formulaire));
      d.close();
    } catch (err) {
      message.textContent = err.message;
      message.hidden = false;
    } finally {
      boutonValider.disabled = false;
    }
  });
  d.addEventListener('close', () => d.remove());
  document.body.append(d);
  d.showModal();
  return d;
}

/** Regroupe des appels rapprochés en un seul. */
export function regrouper(fonction, delai = 150) {
  let minuterie;
  return (...args) => {
    clearTimeout(minuterie);
    minuterie = setTimeout(() => fonction(...args), delai);
  };
}
