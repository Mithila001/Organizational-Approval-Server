# Frontend discussion — deferred handover

**Date:** 2026-11-30  
**Status:** Temporary design discussion / handover; not an implementation plan.

## Purpose

The backend upgrade is being implemented separately. This folder preserves the frontend decisions and proposals discussed while that work is in progress. Once the backend is implemented and verified, use these notes to prepare the frontend implementation plan against the actual contracts.

The application is a compact, desktop-first organizational working environment for employees and administrators who use it repeatedly. It should be visually comfortable, efficient and consistent, with a particularly capable workflow designer. It is not a marketing site, general-purpose diagram tool or permanent beginner tutorial.

## Read in this order

| Document | Content |
|---|---|
| [Application design direction](application-design.md) | Base layouts, visual hierarchy, themes, density, component conventions, popovers and repeat-use UX |
| [Workflow designer](workflow-designer.md) | Canvas, right control panel, nodes, connections, editing, diagnostics and simulation |
| [Frontend handover](implementation-handover.md) | Existing code, library choices, integration boundaries, list components and future development sequence |

## How to interpret the notes

- Owner-confirmed: full-width canvas editor; substantial collapsible right-side workflow control panel including draggable building blocks and detailed configuration/evaluation/records; functional simulation edge animation with red errors and yellow/amber warnings; shared base layout and component geometry; compact professional visual hierarchy; mid-tone colors in light mode; contextual pop-ups; minimal redundant UI text; design for daily and experienced use.
- Earlier proposed details such as exact tabs, palette values, dimensions, shortcuts, package choices, auto-layout algorithm, playback controls and persistence mechanisms are recommendations, not independently finalized business requirements. Adjust them where rendered UX or the backend contract warrants.
- Existing finalized backend business rules, authorization decisions and API contracts take precedence. Do not invent API shapes or change backend rules to match a frontend illustration.
- Do not start implementing this folder while the backend upgrade is in progress unless the owner explicitly requests it. Do not modify the backend plan or duplicate its status tracking here.
- After the frontend work is complete, retain the genuinely useful design/component conventions in permanent documentation as appropriate and remove or archive these temporary discussion notes.

## Related project material

- [Backend upgrade agreed requirements](../../planning/backend-upgrade/AGREED_REQUIREMENTS.md)
- [Workflow architecture and finalized checkpoint rules](../architecture-discussion/workflow-architecture.md) (especially rounds 12–14)
- [Workflow workspace](../architecture-discussion/workflow-workspace.md)
- [Capability and authorization matrix](../architecture-discussion/capability-and-authorization-matrix.md)
- [Earlier frontend refinements and deferred handover](../architecture-discussion/frontend-refinements.md)
- [Backend list conventions](../architecture-discussion/backend-list-conventions.md)

The earlier architecture discussion contains historical proposals alongside final decisions. Prefer the later finalized decisions and verified implementation. In particular, do not restore the old tree-only graph, blocking acknowledgements, or automatic joining of derived Letters.
