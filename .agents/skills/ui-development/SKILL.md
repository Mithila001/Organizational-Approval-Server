---
name: ui-development
description: Design, implement, review, and refine web application interfaces with practical UI/UX judgment, especially desktop-first operational software. Use for page layouts, dashboards, navigation, tables, forms, dialogs, component consistency, themes, UI copy, interaction feedback, performance, animation, and diagram or canvas interfaces. Preserve an existing design when refining; explore a new direction when explicitly redesigning. Work from screenshots, design requirements, or frontend source code. Limit changes to presentation and interaction; do not change backend contracts, authorization, business rules, or general application architecture.
---

# UI development

Design for the hundredth use, not just the first. Make a professional, comfortable working interface that is easy to scan and efficient to operate. Prefer useful design decisions over decoration or generic SaaS conventions.

## Always apply

- Identify the user's primary task and the existing product's visual identity. Read the relevant page, shared components, theme tokens, and [OAS UI guidelines](../../../docs/development/UI_GUIDELINES.md) before changing code. Do not scan unrelated application modules.
- In refinement mode, preserve recognizable layout, theme, and behavior; fix actual shortcomings. In explicit redesign or new-design mode, explore a coherent alternative. Respect the user's requested scope in either mode.
- Prioritize task efficiency, readable hierarchy, shared alignment, appropriate density, and consistent interaction. Keep independent working regions recognizable through surface contrast, spacing and thin boundaries; keep content more prominent than chrome. Use desktop space well by default for working software; adapt to smaller screens without imposing a desktop-first constraint on mobile-first products.
- Remove redundant UI text, unnecessary containers, and extra steps. Keep content, decision-critical information, warnings, and accessible names. Do not replace deleted filler with decoration.
- Use the pinned Ant Design release as the primary library for standard controls, with the theme provider in client/src/app/App.tsx. Reuse OAS wrappers where they enforce application behavior and retain specialized graph and workspace interactions. Do not change the pinned version incidentally. Use restrained, purposeful motion and meaningful semantic colors. Keep implementations understandable and avoid dependencies or abstractions without a clear UI benefit.
- Preserve domain behavior, data visibility, authorization, API contracts, and concurrency safeguards. Treat backend limitations as constraints, not invitations to invent data or weaken controls. Identify required non-UI changes separately.

## Load only relevant guidance

Open the following files selectively; do not read every reference for every task.

| Task | Reference |
| --- | --- |
| Page geometry, responsive layout, typography, palette, theme | [Layout and visual design](references/layout-and-visual-design.md) |
| UI copy, navigation, lists, forms, dialogs, feedback | [Interaction and content](references/interaction-and-content.md) |
| Shared components, styles, implementation, motion, responsiveness | [Components and motion](references/components-and-motion.md) |
| Workflow graphs, diagrams, interactive visualizations and canvases | [Visual workspaces](references/visual-workspaces.md) |

For a focused request, load only its matching reference. For a broad review, first inspect representative pages, identify concrete issues, then load references for affected areas. Follow more specific project conventions unless they conflict with the user's current request.

## Work and verify

1. Establish the task, constraints, primary action, and affected screens. For screenshots, distinguish visible evidence from inferred causes. For source work, locate existing equivalents before creating anything new.
2. Make the smallest coherent design change that solves the problem. When asked to implement, edit the available frontend code; do not stop at general advice. When only a screenshot or brief is available, provide actionable design guidance without claiming source access.
3. Review the whole affected page, including sibling alignment, duplicated headings, wasted width, component geometry, contrast, interactive states, and repeated-use friction. Correct material issues found within scope; do not turn a small fix into an unrelated redesign.
4. When possible, render the affected screens in both existing themes and representative desktop/narrow layouts. Exercise relevant keyboard, loading, empty, error, disabled, long-content, and overflow states. Run proportionate existing frontend checks. Inspect animation performance when motion changes. A build alone is not visual or interaction verification.
5. Report implemented changes, actual checks, significant assumptions, and remaining limitations briefly. Never claim a screenshot, runtime test, or user flow was verified if it was not.
