# Navegador remoto (Playwright/Chromium headless) — usado pelo Browser Use.
FROM node:20-slim
WORKDIR /app
RUN npx --yes playwright@1.49.0 install --with-deps chromium
CMD ["sh", "-c", "sleep infinity"]
