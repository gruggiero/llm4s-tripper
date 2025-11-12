# Docker MCP Gateway Setup Guide

This guide explains how to set up Docker MCP Gateway for real Airbnb integration with llm4s-tripper.

## Prerequisites

1. **Docker Desktop** (not Docker Engine) - Required for MCP Gateway
2. **Docker Desktop with Model Runner** - For running MCP servers
3. **Node.js and npm** - For building and running the application

## Step 1: Install Docker MCP Gateway

The Docker MCP Gateway is included with Docker Desktop. Make sure you have:

```bash
# Verify Docker Desktop is running
docker --version
docker-compose --version

# Check if MCP Gateway is available
docker run --rm docker/mcp-gateway:latest --help
```

## Step 2: Create MCP Gateway Configuration

Create a `.mcp.env` file in your project root:

```bash
# .mcp.env
BRAVE_API_KEY=your_brave_api_key_here
OPENAI_API_KEY=your_openai_api_key_here
ANTHROPIC_API_KEY=your_anthropic_api_key_here
```

## Step 3: Start Docker MCP Gateway

Create a `docker-compose.yml` file for the MCP Gateway:

```yaml
# docker-compose.yml
version: '3.8'

services:
  mcp-gateway:
    image: docker/mcp-gateway:latest
    ports:
      - "9011:9011"
    volumes:
      - "/var/run/docker.sock:/var/run/docker.sock"
      - "/run/host-services/backend.sock:/run/host-services/backend.sock"
    command:
      - --verbose
      - --transport=sse
      - --secrets=docker-desktop:/run/secrets/mcp_secret
      - --servers=brave,wikipedia-mcp,puppeteer,openbnb-airbnb,google-maps
      - --tools=openbnb-airbnb:*
      - --tools=brave_web_search
      - --tools=wikipedia-mcp:*
      - --tools=puppeteer:*
      - --tools=google-maps:*
      - --port=9011
    secrets:
      - mcp_secret

secrets:
  mcp_secret:
    file: ./.mcp.env
```

Start the gateway:

```bash
docker-compose up -d mcp-gateway
```

## Step 4: Verify Gateway is Running

Check the gateway health:

```bash
curl http://localhost:9011/health
```

You should see a response like:
```json
{"status":"ok"}
```

## Step 5: Configure llm4s-tripper

Set environment variables to use the real MCP Gateway:

```bash
# For development with real Airbnb data
export USE_REAL_MCP=true
export TRIPPER_ENV=development

# Or for production
export TRIPPER_ENV=production
```

## Step 6: Test the Integration

Run the application with real MCP integration:

```bash
sbt run
```

The application will now:
- Use Docker MCP Gateway on port 9011 (SSE transport)
- Connect to real Airbnb MCP server
- Retrieve actual Airbnb data
- Fall back to MockMCPServer if gateway is unavailable

## Troubleshooting

### Gateway Not Starting
- Ensure Docker Desktop is running (not just Docker Engine)
- Check that port 9011 is not already in use
- Verify `.mcp.env` file exists and contains valid API keys

### Connection Errors
- Check if Docker MCP Gateway is accessible: `curl http://localhost:9011/health`
- Verify the gateway is running with SSE transport
- Check application logs for transport configuration

### Missing Tools
- Verify the gateway is started with `--servers=openbnb-airbnb`
- Check the gateway logs for server registration
- Ensure the `--tools=openbnb-airbnb:*` flag is set

### Performance Issues
- The first request may be slow as Docker containers are pulled
- Subsequent requests should be faster as containers are cached
- Consider using a local registry for faster container pulls

## Development Workflow

### Local Development (Mock Server)
```bash
# Use MockMCPServer for fast development
export USE_REAL_MCP=false
export TRIPPER_ENV=development
sbt run
```

### Real Integration Testing
```bash
# Use Docker MCP Gateway for real data
export USE_REAL_MCP=true
export TRIPPER_ENV=development
sbt run
```

### Production Deployment
```bash
# Use Docker MCP Gateway in production
export TRIPPER_ENV=production
sbt run
```

## Architecture Overview

```
llm4s-tripper (SSE Transport)
    ↓
http://localhost:9011/mcp
    ↓
Docker MCP Gateway
    ↓
openbnb-airbnb Docker Container (stdio)
    ↓
Real Airbnb API (web scraping)
```

## Benefits of This Approach

1. **Real Data**: Access to actual Airbnb listings and pricing
2. **Scalability**: Docker MCP Gateway manages multiple MCP servers
3. **Reliability**: Graceful fallback to mock server for development
4. **Security**: MCP servers run in isolated Docker containers
5. **Maintainability**: No custom bridge code to maintain

## Next Steps

Once the gateway is set up:
1. Test the Airbnb search functionality
2. Verify data parsing and transformation
3. Update integration tests to work with real data
4. Configure CI/CD pipeline for production deployment
