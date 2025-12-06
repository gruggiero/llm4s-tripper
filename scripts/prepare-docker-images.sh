#!/bin/bash

# Docker Image Preparation Script for MCP Servers
# Prerequisite Task 0.3: Docker Image Preparation
#
# This script pulls all required MCP server Docker images and verifies they work
# Usage: ./scripts/prepare-docker-images.sh

set -e  # Exit on any error

echo "🐳 Starting Docker Image Preparation for MCP Servers..."

# Check if Docker is available
if ! command -v docker &> /dev/null; then
    echo "❌ Error: Docker is not installed or not in PATH"
    exit 1
fi

# Check if Docker daemon is running
if ! docker info &> /dev/null; then
    echo "❌ Error: Docker daemon is not running"
    exit 1
fi

# Required MCP server images
declare -a IMAGES=(
    "mcp/google-maps"
    "mcp/brave-search"
    "mcp/wikipedia-mcp"
    "mcp/puppeteer"
    "mcp/openbnb-airbnb"
    "mcp/fetch"
)

echo "📦 Pulling required MCP server images..."

# Pull all images
for image in "${IMAGES[@]}"; do
    echo "  Pulling $image..."
    docker pull "$image"
    echo "  ✅ Successfully pulled $image"
done

echo ""
echo "🧪 Verifying MCP server images work with JSON-RPC initialization..."

# Test Google Maps MCP server (requires API key)
echo "Testing Google Maps MCP server..."
if [ -n "$GOOGLE_MAPS_API_KEY" ]; then
    response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
        docker run -i --rm -e GOOGLE_MAPS_API_KEY="$GOOGLE_MAPS_API_KEY" mcp/google-maps 2>/dev/null || echo "FAILED")
    
    if [[ "$response" == *"jsonrpc"* ]]; then
        echo "  ✅ Google Maps MCP server responded correctly"
    else
        echo "  ❌ Google Maps MCP server failed to respond properly"
        echo "    Response: $response"
        echo "    Note: Make sure GOOGLE_MAPS_API_KEY is set and valid"
    fi
else
    echo "  ⚠️  Skipping Google Maps test - GOOGLE_MAPS_API_KEY not set"
    echo "    Set GOOGLE_MAPS_API_KEY environment variable to test this server"
fi

# Test Wikipedia MCP server (no API key required)
echo "Testing Wikipedia MCP server..."
response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
    docker run -i --rm mcp/wikipedia-mcp 2>/dev/null || echo "FAILED")

if [[ "$response" == *"jsonrpc"* ]]; then
    echo "  ✅ Wikipedia MCP server responded correctly"
else
    echo "  ❌ Wikipedia MCP server failed to respond properly"
    echo "    Response: $response"
fi

# Test Brave Search MCP server (requires API key)
echo "Testing Brave Search MCP server..."
if [ -n "$BRAVE_API_KEY" ]; then
    response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
        docker run -i --rm -e BRAVE_API_KEY="$BRAVE_API_KEY" mcp/brave-search 2>/dev/null || echo "FAILED")
    
    if [[ "$response" == *"jsonrpc"* ]]; then
        echo "  ✅ Brave Search MCP server responded correctly"
    else
        echo "  ❌ Brave Search MCP server failed to respond properly"
        echo "    Response: $response"
        echo "    Note: Make sure BRAVE_API_KEY is set and valid"
    fi
else
    echo "  ⚠️  Skipping Brave Search test - BRAVE_API_KEY not set"
    echo "    Set BRAVE_API_KEY environment variable to test this server"
fi

# Test Puppeteer MCP server (no API key required)
echo "Testing Puppeteer MCP server..."
response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
    docker run -i --rm mcp/puppeteer 2>/dev/null || echo "FAILED")

if [[ "$response" == *"jsonrpc"* ]]; then
    echo "  ✅ Puppeteer MCP server responded correctly"
else
    echo "  ❌ Puppeteer MCP server failed to respond properly"
    echo "    Response: $response"
fi

# Test Openbnb Airbnb MCP server (no API key required)
echo "Testing Openbnb Airbnb MCP server..."
response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
    docker run -i --rm mcp/openbnb-airbnb 2>/dev/null || echo "FAILED")

if [[ "$response" == *"jsonrpc"* ]]; then
    echo "  ✅ Openbnb Airbnb MCP server responded correctly"
else
    echo "  ❌ Openbnb Airbnb MCP server failed to respond properly"
    echo "    Response: $response"
fi

# Test Fetch MCP server (no API key required)
echo "Testing Fetch MCP server..."
response=$(echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
    docker run -i --rm mcp/fetch 2>/dev/null || echo "FAILED")

if [[ "$response" == *"jsonrpc"* ]]; then
    echo "  ✅ Fetch MCP server responded correctly"
else
    echo "  ❌ Fetch MCP server failed to respond properly"
    echo "    Response: $response"
fi

echo ""
echo "🎉 Docker Image Preparation Complete!"
echo ""
echo "📋 Summary:"
echo "  - Pulled ${#IMAGES[@]} MCP server Docker images"
echo "  - Verified JSON-RPC protocol compatibility"
echo ""
echo "🚀 You can now run the tripper application with MCP support!"
echo ""
echo "💡 Tips:"
echo "  - Set environment variables in .env file for API keys"
echo "  - Use MCP_ENABLED_SERVERS to control which servers are used"
echo "  - Run this script again to update images or verify setup"
