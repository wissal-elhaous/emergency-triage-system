// Écran de la salle d'attente : numéros seulement, aucune donnée personnelle ni médicale.
// Interroge le serveur toutes les 10 secondes ; ne demande aucune connexion.

const $ = (id) => document.getElementById(id);
let decalage = 0;              // heure du serveur − heure du poste
let derniers = new Set();      // numéros déjà appelés, pour signaler les nouveaux

function el(balise, classe, texte) {
  const e = document.createElement(balise);
  if (classe) e.className = classe;
  if (texte !== undefined) e.textContent = texte;
  return e;
}

const heure = (d) => d.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });

function horloge() {
  $('horloge').textContent = heure(new Date(Date.now() + decalage));
}

async function actualiser() {
  try {
    const r = await fetch('/api/affichage', { cache: 'no-store' });
    const d = await r.json();
    if (!d.ok) throw new Error(d.message);
    decalage = new Date(d.maintenant) - Date.now();

    const appels = $('appels');
    appels.replaceChildren();
    if (d.appels.length === 0) {
      appels.append(el('li', 'aucun', 'Aucun appel en cours'));
    }
    d.appels.slice(0, 6).forEach((a, i) => {
      const li = el('li', `appel${i === 0 ? ' dernier' : ''}${derniers.size && !derniers.has(a.numero) ? ' nouveau' : ''}`);
      li.append(el('span', 'numero', `N° ${a.numero}`), el('span', 'fleche', '→'), el('span', 'salle', a.box),
        el('span', 'heure', heure(new Date(a.heure))));
      appels.append(li);
    });
    derniers = new Set(d.appels.map((a) => a.numero));

    const attente = $('attente');
    attente.replaceChildren(...(d.attente.length
      ? d.attente.map((a) => el('li', null, String(a.numero)))
      : [el('li', 'aucun', 'Personne')]));
    $('titre-attente').textContent = `En attente (${d.attente.length})`;
    $('moyenne').textContent = d.attenteMoyenne == null ? ''
      : `Attente moyenne aujourd'hui avant la prise en charge : ${d.attenteMoyenne} min`;
    horloge();
  } catch (err) {
    $('moyenne').textContent = 'Affichage momentanément indisponible.';
  }
}

actualiser();
setInterval(actualiser, 10000);
setInterval(horloge, 15000);
