import './updates.css';
import type { Scene, SceneContext, SceneModule } from '../../scene';
import type { PendingUpdate, WorldState } from '../../types';
import { rows, versionParts } from './model';

const SVG_NS = 'http://www.w3.org/2000/svg';
const SHIELD_PATH = 'M12 2 4 5v6c0 5 3.4 9.7 8 11 4.6-1.3 8-6 8-11V5z';
const PIN_COLOR = '#9fd8ff';

export const updatesModule: SceneModule = {
  type: 'updates',
  isEligible: (_, state) => state.updates.length > 0,
  create: () => new UpdatesScene(),
};

class UpdatesScene implements Scene {
  private root!: HTMLElement;
  private updates: PendingUpdate[] = [];

  mount(container: HTMLElement, ctx: SceneContext): void {
    this.updates = ctx.state.updates;
    this.root = el('div', 'updates-scene');
    container.append(this.root);
    this.render();
  }

  update(state: WorldState): void {
    // An empty list keeps the last one on screen until the scene rotates away.
    if (state.updates.length === 0) return;
    this.updates = state.updates;
    this.render();
  }

  unmount(): void {
    // The host removes the scene's DOM.
  }

  private render(): void {
    const { shown, more } = rows(this.updates.length);
    const list = el('div', 'list');
    for (const update of this.updates.slice(0, shown)) {
      list.append(row(update));
    }
    this.root.replaceChildren(el('h1', 'heading', 'Updates available'), list);
    if (more > 0) {
      this.root.append(el('div', 'more', `and ${more} more`));
    }
  }
}

function row(update: PendingUpdate): HTMLElement {
  const node = el('div', update.pinned ? 'row pinned' : 'row');
  const icon = el('div', 'icon');
  if (update.pinned) icon.append(shield());
  const { plain, bold } = versionParts(update);
  const version = el('div', 'version', plain);
  if (bold) version.append(el('b', '', bold));
  node.append(icon, el('div', 'name', update.name), version);
  return node;
}

function shield(): SVGElement {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  const path = document.createElementNS(SVG_NS, 'path');
  path.setAttribute('d', SHIELD_PATH);
  path.setAttribute('fill', PIN_COLOR);
  svg.append(path);
  return svg;
}

function el(tag: string, className: string, text?: string): HTMLElement {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}
