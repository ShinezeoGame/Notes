// Navigation entre les sections de l'application : barre verticale à gauche sur ordinateur, barre d'onglets en bas sur
// téléphone (les sections qui n'y tiennent pas sont dans « Plus »). Les sections sont réunies par usage (Organisation,
// Maison, Outils) ; ordre à l'intérieur d'un groupe et sections masquées : réglages d'apparence.
import { useEffect, useLayoutEffect, useRef, useState, type MouseEvent } from 'react';
import { createPortal } from 'react-dom';
import type { SectionId } from '../lib/appearance';
import type { ConnStatus } from '../lib/yjs';
import { promptInstall, useInstallState } from '../lib/pwa';
import { getSettings, updateSettings, useSettings } from '../lib/settings';
import { useMediaQuery } from '../lib/hooks';
import { isDesktopLocal } from '../lib/desktop';
import { Icon } from '../icons/Icon';
import type { IconName } from '../icons/registry';
import { OstalLogo } from './Logo';
import { t } from '../lib/i18n';

export type SectionGroupId = 'main' | 'organize' | 'house' | 'tools';

/** Groupes de la navigation, dans leur ordre d'affichage (l'accueil, seul, n'a pas de titre). */
export const SECTION_GROUPS: { id: SectionGroupId; label: string }[] = [
  { id: 'main', label: '' },
  { id: 'organize', label: t('Organisation') },
  { id: 'house', label: t('Maison') },
  { id: 'tools', label: t('Outils') },
];

/** `short` : libellé de la barre d'onglets du téléphone ; `hint` : ce que contient la section, en quelques mots. */
export const SECTIONS: Record<SectionId, { label: string; short: string; icon: IconName; hash: string; group: SectionGroupId; hint: string }> = {
  home: {
    label: t('Accueil'),
    short: t('Accueil'),
    icon: 'dashboard',
    hash: '#/',
    group: 'main',
    hint: t('Vos widgets : horloge, météo, tâches, raccourcis…'),
  },
  notes: {
    label: t('Notes'),
    short: t('Notes'),
    icon: 'note',
    hash: '#/notes',
    group: 'organize',
    hint: t('Pages de notes, listes et idées, à partager'),
  },
  agenda: {
    label: t('Agenda'),
    short: t('Agenda'),
    icon: 'calendar',
    hash: '#/agenda',
    group: 'organize',
    hint: t('Vos agendas Google, Outlook ou iCal réunis'),
  },
  papers: {
    label: t('Papiers'),
    short: t('Papiers'),
    icon: 'papers',
    hash: '#/papiers',
    group: 'organize',
    hint: t('Vos documents importants et leurs échéances'),
  },
  smarthome: {
    label: t('Objets connectés'),
    short: t('Maison'),
    icon: 'bulb',
    hash: '#/maison',
    group: 'house',
    hint: t('Lumières, prises, volets… avec Home Assistant'),
  },
  cameras: {
    label: t('Caméras'),
    short: t('Caméras'),
    icon: 'cctv',
    hash: '#/cameras',
    group: 'house',
    hint: t('Le direct de vos caméras de surveillance'),
  },
  homelab: {
    label: t('Homelab'),
    short: t('Homelab'),
    icon: 'server',
    hash: '#/homelab',
    group: 'house',
    hint: t('L’état de vos serveurs et applications'),
  },
  media: {
    label: t('Films et séries'),
    short: t('Films'),
    icon: 'film',
    hash: '#/films',
    group: 'house',
    hint: t('Demander un film ou une série à Seerr'),
  },
  pdf: {
    label: t('Atelier PDF'),
    short: t('PDF'),
    icon: 'filePdf',
    hash: '#/pdf',
    group: 'tools',
    hint: t('Signer, remplir, annoter et assembler des PDF'),
  },
  // Visible seulement quand l'espace a des documents ou des sites perso (voir PersoView).
  perso: {
    label: t('Perso'),
    short: t('Perso'),
    icon: 'user',
    hash: '#/perso',
    group: 'tools',
    hint: t('Vos documents et sites, rien qu’à vous'),
  },
};

/** Sections visibles réunies par groupe (groupes vides retirés), dans l'ordre choisi à l'intérieur de chaque groupe. */
export function groupSections(order: SectionId[], hidden: SectionId[] = []): { id: SectionGroupId; label: string; ids: SectionId[] }[] {
  return SECTION_GROUPS.map((g) => ({ ...g, ids: order.filter((id) => SECTIONS[id].group === g.id && !hidden.includes(id)) })).filter((g) => g.ids.length);
}

/** Sections visibles dans l'ordre de la navigation (groupe après groupe). */
export function navOrder(order: SectionId[], hidden: SectionId[] = []): SectionId[] {
  return groupSections(order, hidden).flatMap((g) => g.ids);
}

export const STATUS_LABEL: Record<ConnStatus, string> = {
  offline: t('Hors ligne (appareil seul)'),
  connecting: t('Connexion au serveur…'),
  connected: t('Synchronisé'),
  disconnected: t('Déconnecté – nouvelle tentative…'),
  denied: t('Accès refusé par le serveur'),
  outdated: t('Mise à jour d’Ostal nécessaire'),
};

/** État de la synchronisation en mots ; l'espace de l'application pour ordinateur reste sur cet ordinateur. */
export function statusLabel(status: ConnStatus): string {
  return status === 'connected' && isDesktopLocal() ? t('Enregistré sur cet ordinateur') : STATUS_LABEL[status];
}

/** Sections affichées sur la barre d'onglets du téléphone, avant « Plus ». */
const MOBILE_TABS = 4;

type Props = {
  active: SectionId;
  sections: SectionId[];
  hidden: SectionId[];
  status: ConnStatus;
  mobile: boolean;
  onNavigate: (section: SectionId) => void;
  onSearch: () => void;
  onSettings: () => void;
  onCustomize: () => void;
};

/** Pastille posée sous la section ouverte, qui glisse d'une section à l'autre (barre de gauche, barre du téléphone). */
function useNavPill(key: string) {
  const ref = useRef<HTMLElement | null>(null);
  const [pill, setPill] = useState<{ x: number; y: number; w: number; h: number; moving: boolean } | null>(null);
  useLayoutEffect(() => {
    const box = ref.current;
    if (!box) return;
    const place = () => {
      const el = box.querySelector<HTMLElement>('.nb-nav-item--active');
      // Pas de glissement à la première pose : la pastille apparaît directement à sa place.
      setPill((p) => (el ? { x: el.offsetLeft, y: el.offsetTop, w: el.offsetWidth, h: el.offsetHeight, moving: p !== null } : null));
    };
    place();
    const observer = new ResizeObserver(place);
    observer.observe(box);
    return () => observer.disconnect();
  }, [key]);
  const node = pill ? (
    <span
      className={`nb-nav-pill${pill.moving ? ' nb-nav-pill--moving' : ''}`}
      style={{ transform: `translate(${pill.x}px, ${pill.y}px)`, width: pill.w, height: pill.h }}
      aria-hidden="true"
    />
  ) : null;
  const setRef = (el: HTMLElement | null) => {
    ref.current = el;
  };
  return { setRef, node };
}

export function AppNav({ active, sections, hidden, status, mobile, onNavigate, onSearch, onSettings, onCustomize }: Props) {
  const settings = useSettings();
  const install = useInstallState();
  // Proposition d'installation seulement sur ordinateur (tablettes et téléphones ont l'application Android).
  const pointer = useMediaQuery('(pointer: fine)');
  const [moreOpen, setMoreOpen] = useState(false);
  const groups = groupSections(sections, hidden);
  const visible = groups.flatMap((g) => g.ids);
  const collapsed = !mobile && settings.navCollapsed;
  const pill = useNavPill(`${active}|${collapsed}|${mobile}|${moreOpen}|${visible.join()}`);
  // Barre repliée : nom de la section dans une bulle, à droite de l'icône survolée.
  const [tip, setTip] = useState<{ label: string; x: number; y: number } | null>(null);
  const tipProps = (label: string) =>
    collapsed
      ? {
          'aria-label': label,
          onMouseEnter: (e: MouseEvent<HTMLElement>) => {
            const r = e.currentTarget.getBoundingClientRect();
            setTip({ label, x: r.right, y: r.top + r.height / 2 });
          },
          onMouseLeave: () => setTip(null),
        }
      : {};
  useEffect(() => setTip(null), [active, collapsed]);

  useEffect(() => {
    if (!moreOpen) return;
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setMoreOpen(false);
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [moreOpen]);

  const item = (id: SectionId, extraClass = '', label = SECTIONS[id].label) => {
    const s = SECTIONS[id];
    return (
      <button
        key={id}
        type="button"
        className={`nb-nav-item${active === id ? ' nb-nav-item--active' : ''}${extraClass}`}
        onClick={() => {
          setMoreOpen(false);
          onNavigate(id);
        }}
        aria-current={active === id ? 'page' : undefined}
        title={collapsed ? undefined : s.hint}
        {...tipProps(s.label)}
      >
        <Icon name={s.icon} size={mobile ? 22 : 19} />
        <span className="nb-nav-label">{label}</span>
      </button>
    );
  };

  if (mobile) {
    const tabs = visible.slice(0, MOBILE_TABS);
    const more = visible.slice(MOBILE_TABS);
    const moreActive = more.includes(active);
    // « Plus » : les autres sections, sous le titre de leur groupe.
    const moreGroups = groups.map((g) => ({ ...g, ids: g.ids.filter((id) => more.includes(id)) })).filter((g) => g.ids.length);
    return (
      <>
        <nav className="nb-tabbar" aria-label={t('Sections')} ref={pill.setRef}>
          {pill.node}
          {tabs.map((id) => item(id, '', SECTIONS[id].short))}
          <button type="button" className={`nb-nav-item${moreActive || moreOpen ? ' nb-nav-item--active' : ''}`} onClick={() => setMoreOpen((v) => !v)}>
            <Icon name="dots" size={22} />
            <span className="nb-nav-label">{t('Plus')}</span>
          </button>
        </nav>
        {moreOpen ? (
          <div className="nb-sheet-backdrop" onClick={() => setMoreOpen(false)}>
            <div className="nb-sheet" role="dialog" aria-label={t('Plus')} onClick={(e) => e.stopPropagation()}>
              {moreGroups.map((g) => (
                <div key={g.id} className="nb-sheet-group">
                  {g.label ? <div className="nb-nav-group-label">{g.label}</div> : null}
                  <div className="nb-sheet-grid">{g.ids.map((id) => item(id, ' nb-nav-item--tile'))}</div>
                </div>
              ))}
              <div className="nb-sheet-group">
                <div className="nb-nav-group-label">{t('Ostal')}</div>
                <div className="nb-sheet-grid">
                  <button type="button" className="nb-nav-item nb-nav-item--tile" onClick={() => (setMoreOpen(false), onSearch())}>
                    <Icon name="search" size={22} />
                    <span className="nb-nav-label">{t('Rechercher')}</span>
                  </button>
                  <button type="button" className="nb-nav-item nb-nav-item--tile" onClick={() => (setMoreOpen(false), onCustomize())}>
                    <Icon name="palette" size={22} />
                    <span className="nb-nav-label">{t('Personnaliser')}</span>
                  </button>
                  <button type="button" className="nb-nav-item nb-nav-item--tile" onClick={() => (setMoreOpen(false), onSettings())}>
                    <Icon name="settings" size={22} />
                    <span className="nb-nav-label">{t('Réglages')}</span>
                  </button>
                </div>
              </div>
              <div className="nb-sheet-status">
                <span className={`nb-status nb-status--${status}`} /> {statusLabel(status)}
              </div>
            </div>
          </div>
        ) : null}
      </>
    );
  }

  return (
    <nav className={`nb-rail${collapsed ? ' nb-rail--collapsed' : ''}`} aria-label={t('Sections')}>
      <div className="nb-rail-head">
        <OstalLogo size={22} className="nb-workspace-avatar" />
        <span className="nb-rail-name">{t('Ostal')}</span>
        <span className={`nb-status nb-status--${status}`} title={statusLabel(status)} />
        <button
          type="button"
          className="nb-icon-btn nb-icon-btn--sm nb-rail-collapse"
          onClick={() => updateSettings({ navCollapsed: !getSettings().navCollapsed })}
          title={collapsed ? t('Déplier la barre') : t('Replier la barre')}
          aria-label={collapsed ? t('Déplier la barre') : t('Replier la barre')}
        >
          <Icon name={collapsed ? 'chevronRight' : 'chevronLeft'} size={16} />
        </button>
      </div>
      <button type="button" className="nb-nav-item nb-rail-search" onClick={onSearch} title={collapsed ? undefined : t('Rechercher (Ctrl+K)')} {...tipProps(t('Rechercher'))}>
        <Icon name="search" size={18} />
        <span className="nb-nav-label">{t('Rechercher')}</span>
        <kbd className="nb-nav-kbd">{t('Ctrl K')}</kbd>
      </button>
      <div className="nb-rail-sections" ref={pill.setRef}>
        {pill.node}
        {groups.map((g) => (
          <div key={g.id} className="nb-nav-group" role="group" aria-label={g.label || undefined}>
            {g.label ? <div className="nb-nav-group-label">{g.label}</div> : null}
            {g.ids.map((id) => item(id))}
          </div>
        ))}
      </div>
      <div className="nb-rail-foot">
        {install.canInstall && pointer ? (
          <button
            type="button"
            className="nb-nav-item"
            onClick={() => void promptInstall()}
            {...tipProps(t('Installer l’application'))}
          >
            <Icon name="download" size={18} />
            <span className="nb-nav-label">{t('Installer l’application')}</span>
          </button>
        ) : null}
        <button type="button" className="nb-nav-item" onClick={onCustomize} {...tipProps(t('Personnaliser'))}>
          <Icon name="palette" size={18} />
          <span className="nb-nav-label">{t('Personnaliser')}</span>
        </button>
        <button type="button" className="nb-nav-item" onClick={onSettings} {...tipProps(t('Réglages'))}>
          <Icon name="settings" size={18} />
          <span className="nb-nav-label">{t('Réglages')}</span>
        </button>
      </div>
      {tip
        ? // Hors de la barre : elle peut couper ce qui dépasse (défilement, flou du thème Verre).
          createPortal(
            <div className="nb-nav-tip" style={{ left: tip.x + 12, top: tip.y }} role="presentation">
              {tip.label}
            </div>,
            document.body,
          )
        : null}
    </nav>
  );
}
