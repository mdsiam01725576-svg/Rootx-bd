FROM node:22-alpine
WORKDIR /app
COPY server.js ./
RUN mkdir -p /data && chown -R node:node /app /data
ENV PORT=8080
ENV DATA_DIR=/data
USER node
EXPOSE 8080
CMD ["node", "server.js"]
