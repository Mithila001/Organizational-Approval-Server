// The authoritative OAS palette: both CSS/Tailwind and Ant Design consume these roles.
// Light is the approved blue-led theme. Dark retains its existing palette until reviewed.
export type Theme = 'light' | 'dark'

const light = {
  'page': '#E9EEF4',
  'surface': '#FAFBFC',
  'sidebar': '#075CD1',
  'muted-surface': '#F0F3F7',
  'border': '#C9D3DF',
  'text': '#1B2737',
  'muted': '#4D6075',
  'primary': '#075CD1',
  'primary-soft': '#E7F0FE',
  'on-primary': '#FFFFFF',
  'hover': '#E7F0FE',
  'success': '#087F49',
  'success-soft': '#E6F4EC',
  'warning': '#815A16',
  'warning-soft': '#FFF1D5',
  'danger': '#D11F36',
  'danger-soft': '#FDE8EB',
  'shadow': '0 10px 32px #24364c24',
  'panel-shadow': 'none',
  'field': '#FAFBFC',
  'header': '#075CD1',
  'primary-hover': '#034CB9',
  'disabled-bg': '#E2E8F0',
  'disabled-text': '#62758D',
  'teal': '#216C78',
  'teal-soft': '#DEF0F1',
  'divider': '#E0E6ED',
  'control-border': '#77869A',
  'nav-selected': '#0042AD',
  'nav-text': '#FFFFFF',
  'nav-muted': '#E7F0FE',
  'nav-hover': '#064EBB',
  'nav-line': '#FFFFFF40',
  'warning-fill': '#F6B73C',
  'on-warning': '#3D2B08',
  'neutral-fill': '#64748B',
  'danger-hover': '#B5192D',
}

const dark: typeof light = {
  'page': '#17212e',
  'surface': '#263648',
  'sidebar': '#1d2b3b',
  'muted-surface': '#2a3a4e',
  'border': '#3d4e62',
  'text': '#e0e8f2',
  'muted': '#aebed1',
  'primary': '#9ac1f1',
  'primary-soft': '#30445f',
  'on-primary': '#142539',
  'hover': '#2d3c50',
  'success': '#8acba6',
  'success-soft': '#29483a',
  'warning': '#e4ba72',
  'warning-soft': '#4b3e2b',
  'danger': '#f4a1a1',
  'danger-soft': '#51333b',
  'shadow': '0 10px 32px #10172266',
  'panel-shadow': '0 1px 3px #0d17252c',
  'field': '#202c3b',
  'header': '#1d2b3b',
  'primary-hover': '#a1c4ee',
  'disabled-bg': '#344457',
  'disabled-text': '#a4b2c5',
  'teal': '#92d2d7',
  'teal-soft': '#25494e',
  'divider': '#3d4e62',
  'control-border': '#3d4e62',
  'nav-selected': '#30445f',
  'nav-text': '#e0e8f2',
  'nav-muted': '#aebed1',
  'nav-hover': '#2d3c50',
  'nav-line': '#3d4e62',
  'warning-fill': '#e4ba72',
  'on-warning': '#142539',
  'neutral-fill': '#aebed1',
  'danger-hover': '#f4a1a1',
}

export const palettes = { light, dark }

export function applyTheme(theme: Theme) {
  const root = document.documentElement
  root.dataset.theme = theme
  for (const [role, value] of Object.entries(palettes[theme])) {
    root.style.setProperty('--ui-' + role, value)
  }
}
