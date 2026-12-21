export const environment = {
  production: true,
  /**
   * Leave empty when the frontend and backend share a domain (Docker setup, nginx proxies /api).
   * Set it to the backend URL when the frontend is hosted on its own, e.g. on GitHub Pages.
   */
  apiUrl: '',
  mapStyle: 'https://tiles.openfreemap.org/styles/dark',
};
