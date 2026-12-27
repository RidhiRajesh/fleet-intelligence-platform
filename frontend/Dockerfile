
# Stage 1: Build the React application
FROM node:22-alpine AS builder

WORKDIR /app

# Copy dependency manifests
COPY package*.json ./

# Install exact dependencies from package-lock.json
RUN npm ci

# Copy frontend source
COPY . .

# Generate production build
RUN npm run build

# Stage 2: Serve the React application using Nginx
FROM nginx:1.27-alpine

LABEL org.opencontainers.image.source="https://github.com/RidhiRajesh/fleet-intelligence-platform"

# Replace default Nginx configuration
COPY nginx.conf /etc/nginx/conf.d/default.conf

# Copy production build from builder stage
COPY --from=builder /app/dist /usr/share/nginx/html

EXPOSE 80
