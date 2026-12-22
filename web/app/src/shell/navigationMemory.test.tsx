// @vitest-environment happy-dom
import { act, createElement, useRef } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { MemoryRouter, NavigationType, Route, Routes, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('@/data/music/queries', () => ({
  useLibraryPlaylists: () => ({ data: [] }),
  useSignedIn: () => false,
  prefetchPageData: () => {},
}));

vi.mock('@/data/spotify/queries', () => ({
  useSpotifyPlaylists: () => ({ data: [] }),
}));

vi.mock('@/extension/useExtensionUpdate', () => ({
  useExtensionUpdate: () => ({ state: 'current' }),
}));

vi.mock('@/extension/useSpotifyAuth', () => ({
  useSpotifySignedIn: () => false,
}));

vi.mock('./AccountButton', () => ({
  AccountButton: () => null,
}));

import { Sidebar } from './Sidebar';
import {
  getLastNonSettingsHref,
  getLastSearchHref,
  getSavedRouteScroll,
  recordLocation,
  resetNavigationMemory,
  resolveScrollTopForNavigation,
  saveRouteScroll,
  useRouteMemoryAndScroll,
} from './navigationMemory';

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

function Harness() {
  const scrollRef = useRef<HTMLElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const location = useLocation();
  useRouteMemoryAndScroll(scrollRef, contentRef);

  return createElement(
    'div',
    null,
    createElement(Sidebar),
    createElement(
      'main',
      { ref: scrollRef, id: 'scrollable-page' },
      createElement(
        'div',
        { ref: contentRef, 'data-testid': 'location' },
        `${location.pathname}${location.search}`,
      ),
      createElement(
        Routes,
        null,
        createElement(Route, { path: '/home', element: createElement('div', null, 'Home') }),
        createElement(Route, { path: '/search', element: createElement('div', null, 'Search') }),
        createElement(Route, { path: '/settings