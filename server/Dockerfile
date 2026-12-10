# The One Meet live results server. Build the app first, from the repository root:
#   ./gradlew :server:installDist
#   docker build -t onemeet-server server
# Run it with a volume for its data file (health check: GET /health):
#   docker run -p 8080:8080 -v onemeet-data:/data -e ONEMEET_PUBLIC_URL=https://live.example.org -e ONEMEET_CREATE_KEY=... onemeet-server
# or on object storage, with no volume (any number of instances; docs/results-server.md lists the settings):
#   docker run -p 8080:8080 -e ONEMEET_SECRET=... -e ONEMEET_S3_BUCKET=live -e ONEMEET_S3_ENDPOINT=https://<account>.r2.cloudflarestorage.com \
#     -e ONEMEET_S3_ACCESS_KEY=... -e ONEMEET_S3_SECRET_KEY=... -e ONEMEET_PUBLIC_URL=https://live.example.org onemeet-server
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 onemeet && mkdir /data && chown onemeet /data
COPY build/install/onemeet-server /app
USER onemeet
ENV PORT=8080 ONEMEET_DB=/data/onemeet-live.db
EXPOSE 8080
VOLUME /data
ENTRYPOINT ["/app/bin/onemeet-server"]
