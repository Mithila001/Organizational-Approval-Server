---
name: Organizational Approval System
description: A compact, blue-led workspace for organizational correspondence and approvals.
colors:
  light-page: "#DCE5EF"
  light-surface: "#F1F5F8"
  light-muted-surface: "#E4EDF5"
  light-border: "#B8C9D9"
  light-control-border: "#657F98"
  light-text: "#172C40"
  light-muted: "#465E73"
  light-primary: "#1559B4"
  light-primary-hover: "#104888"
  light-nav-selected: "#083C84"
  dark-page: "#1D2B3A"
  dark-surface: "#35485B"
  dark-muted-surface: "#40566B"
  dark-border: "#647D92"
  dark-control-border: "#A9BAC8"
  dark-text: "#F1F5F8"
  dark-muted: "#C9D7E2"
  dark-shell: "#16447D"
  dark-nav-selected: "#0B2E59"
  dark-primary-action: "#285DA8"
  dark-primary-accent: "#B3D4FF"
  on-primary: "#FFFFFF"
  signout: "#BA2F41"
typography:
  body:
    fontFamily: "Segoe UI, system-ui, sans-serif"
    fontSize: "15px"
    lineHeight: 1.5
  title:
    fontFamily: "Segoe UI, system-ui, sans-serif"
    fontSize: "24px"
    fontWeight: 650
    lineHeight: 1.25
    letterSpacing: "-0.025em"
  panel:
    fontFamily: "Segoe UI, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 650
    lineHeight: 1.4
rounded:
  control: "6px"
  panel: "8px"
spacing:
  page: "20px"
  panel: "16px"
  gap: "16px"
components:
  button-primary:
    backgroundColor: "{colors.light-primary}"
    textColor: "{colors.on-primary}"
    rounded: "{rounded.control}"
    height: "36px"
  panel:
    backgroundColor: "{colors.light-surface}"
    rounded: "{rounded.panel}"
    padding: "{spacing.panel}"
---

# Design System: Organizational Approval System

## Overview

OAS is a compact desktop-first working environment. Its visual language is calm, practical and blue-led: a strong navigation shell frames a quieter working area, with clear regions, restrained decoration and task-focused content. These words describe the existing direction, not a new visual identity.

This is a reference to the current implementation and approved visual goals, not a promise that every screen conforms. [UI guidelines](docs/development/UI_GUIDELINES.md) own broader interaction guidance; [palette.ts](client/src/styles/palette.ts), [global styles](client/src/styles/index.css), [shared styles](client/src/styles/components.css), and [App.tsx](client/src/app/App.tsx) own executable values. Frontmatter records representative balanced-size values for discovery; update it and the sidecar when those sources change. Avoid copying snapshot values into components.

## Colors

The light theme uses saturated blue navigation and cool, subdued neutral working surfaces, avoiding a large expanse of pure white. Dark mode retains the same identity with blue-slate surfaces, a deeper shell and light text. The frontmatter samples key roles in both themes; the palette source contains the complete semantic colors, states and soft fills.

- Use semantic roles for page, surface, muted surface, border, divider and control boundary; they serve different purposes. Use foreground accent for links and focus, and primary-action for filled buttons. In dark mode these are deliberately different colors.
- Use solid blue for primary actions, red for destructive actions, green for positive status and amber for warnings; table status tags use softer semantic fills. Add labels or icons so meaning does not depend on color alone. Sign-out uses a neutral navigation treatment.
- Clear Slate increases dark surface separation in response to the owner's concern about distinguishing components. Review representative dashboard, dense list and workspace screens at a glance in both themes before adjusting the shared palette. Preserve text and essential control contrast and the separation of page, panel and controls; do not treat the present dark values as proof that every component is sufficiently distinct.
- Check normal text at 4.5:1 and large text and essential non-text indicators at 3:1 against their actual adjacent backgrounds. Decorative boundaries are assessed in context.

## Typography

Segoe UI with system sans-serif fallbacks is used throughout. The balanced setting uses 15px body, 14px small and label text, 13px secondary text, 16px panel headings and 24px page titles. Page titles and panel headings use weight 650. Body line height is 1.5; Letter prose uses 1.65.

Text-size preferences change this scale: compact body/panel/title are 14/15/22px, balanced 15/16/24px, and larger 16/18/26px. Use the shared font variables and test long labels and the larger setting rather than fixing text dimensions in a page.

## Layout

The shell has a 48px header and a 210px sidebar, collapsing to 56px. Content uses 20px page padding; panels and peer gaps typically use 16px, with 8px for closely related items and 24px for larger groups when appropriate. Panels in the shared two-column grid stack when their container is at most 760px wide. At a viewport width of 760px or less the sidebar collapses and page, panel and gap spacing become 12px. Preserve labels and keyboard access when space is limited.

Use the shared shell, standard pages, list pages, split Letter workspaces and full-canvas workflow designer as appropriate. Align peer edges and insets; group related content by proximity instead of nesting cards for every subsection.

## Elevation & Depth

Ordinary panels are flat: page and panel colors, a thin boundary and spacing establish hierarchy. Internal dividers are quieter than panel boundaries. Elevated overlays can use restrained shadow; the palette defines a theme-specific overlay shadow. Avoid decorative floating shadows on ordinary panels.

## Shapes

Panels use an 8px radius and a 1px boundary; controls use a 6px radius and typically 36px height. Essential control boundaries are stronger than decorative panel borders. Preserve compact geometry without clipping long content or reducing usable targets.

## Components

- **Buttons:** Reuse the Ant Design-backed shared controls. Primary actions use the filled action role and light text; secondary controls use a surface and visible boundary; ghost controls are quieter. Shared link buttons have 12px horizontal padding and 140ms color transitions. Hover changes fill or border; focus remains visible. Destructive actions use the shared danger treatment.
- **Fields:** Shared fields use the field surface, control boundary, 6px radius and 36px minimum height. Hover strengthens the border; keyboard focus uses a primary border and a 3px translucent ring. Invalid, read-only and disabled states are distinct. Ant Design controls use the configured theme.
- **Panels and tables:** Panels use a restrained boundary and 16px interior padding. Tables have a muted header, subtle row separators and a hover surface; shared rows are typically 44px high. Let wide tables scroll instead of truncating essential information.
- **Navigation:** The blue shell uses light text and icons, a darker hover and selected background, and a visible selected marker. The sidebar collapses to icons with accessible names. Sign-out remains at its bottom.
- **Status and feedback:** Reuse shared badges, empty states and notifications. Keep status labels readable, and provide actionable inline or dialog feedback for critical errors rather than relying only on a toast.
- **Motion:** State transitions are subtle, commonly 130–150ms; dialogs and notifications have short entrance effects. Honor reduced-motion preferences. Hover is supplemental: keyboard focus and touch access must remain usable.

## Do's and Don'ts

### Do

- **Do** use shared controls and semantic theme roles in both themes.
- **Do** keep independent work regions recognizable through surface, spacing and boundary together.
- **Do** review hover, selected, focus, disabled and error states on their actual backgrounds, including dark mode.
- **Do** test representative dense and narrow layouts, text-size preferences and keyboard operation when visual behavior changes.

### Don't

- **Don't** replace the subdued light working area with large pure-white surfaces or make dark mode a mechanical inversion.
- **Don't** use color alone for status or make every secondary control colorful.
- **Don't** use strong decorative outlines, stripes or shadows to compensate for unclear grouping.
- **Don't** introduce page-specific hex values where an existing semantic role fits.
