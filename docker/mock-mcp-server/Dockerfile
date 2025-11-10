FROM python:3.11-slim

WORKDIR /app

# Copy the mock server application
COPY app.py .

# Expose the MCP server port
EXPOSE 9011

# Health check to verify the server is running
HEALTHCHECK --interval=30s --timeout=10s --start-period=5s --retries=3 \
  CMD python -c "import requests; requests.get('http://localhost:9011/health', timeout=5)" || exit 1

# Run the mock MCP server
CMD ["python", "-u", "app.py", "9011"]
