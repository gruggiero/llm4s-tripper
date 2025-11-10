#!/usr/bin/env python3
"""
Simple Mock MCP Server for testing purposes.
Implements basic JSON-RPC endpoints for MCP protocol.
"""

import json
import sys
from http.server import HTTPServer, BaseHTTPRequestHandler
from typing import Dict, Any, List
import threading
import time

class MockMCPServer(BaseHTTPRequestHandler):
    """Mock MCP Server implementing basic JSON-RPC endpoints."""
    
    def log_message(self, format, *args):
        """Override to see all HTTP requests"""
        print(f"[HTTP] {format % args}")
    
    def do_GET(self):
        """Handle GET requests for health checks."""
        print(f"[DEBUG] Received GET request to {self.path}")
        if self.path == "/health":
            self.send_response(200)
            self.send_header('Content-type', 'application/json')
            self.end_headers()
            health_response = {
                "status": "healthy",
                "timestamp": time.time(),
                "server": "mock-mcp-server"
            }
            self.wfile.write(json.dumps(health_response).encode('utf-8'))
        else:
            print(f"[DEBUG] GET request to unknown path: {self.path}")
            self.send_response(404)
            self.end_headers()
    
    def do_POST(self):
        """Handle POST requests for JSON-RPC calls."""
        print(f"[DEBUG] Received POST request to {self.path}")
        print(f"[DEBUG] Headers: {dict(self.headers)}")
        
        try:
            content_length = int(self.headers.get('Content-Length', 0))
            transfer_encoding = self.headers.get('Transfer-Encoding', '').lower()
            
            print(f"[DEBUG] Content-Length: {content_length}")
            print(f"[DEBUG] Transfer-Encoding: {transfer_encoding}")
            
            if content_length > 0:
                # Read using Content-Length
                post_data = self.rfile.read(content_length)
                print(f"[DEBUG] Raw post data length: {len(post_data)}")
            elif 'chunked' in transfer_encoding:
                # Read and decode chunked data
                chunks = []
                while True:
                    # Read chunk size line
                    chunk_size_line = self.rfile.readline().decode('utf-8').strip()
                    if not chunk_size_line:
                        break
                    
                    # Parse chunk size (hexadecimal)
                    chunk_size = int(chunk_size_line, 16)
                    print(f"[DEBUG] Chunk size: {chunk_size} (hex: {chunk_size_line})")
                    
                    # End of chunks
                    if chunk_size == 0:
                        # Read trailing CRLF after end marker
                        self.rfile.readline()
                        break
                    
                    # Read chunk data
                    chunk_data = self.rfile.read(chunk_size)
                    chunks.append(chunk_data)
                    print(f"[DEBUG] Read chunk data: {chunk_data.decode('utf-8')}")
                    
                    # Read trailing CRLF after chunk data
                    self.rfile.readline()
                
                # Combine all chunks
                post_data = b''.join(chunks)
                print(f"[DEBUG] Combined chunked data length: {len(post_data)}")
            else:
                print(f"[DEBUG] No content length or chunked encoding")
                self.send_error(400, "Missing Content-Length or Transfer-Encoding")
                return
            
            request_text = post_data.decode('utf-8')
            print(f"[DEBUG] Request text: {request_text}")
            
            request = json.loads(request_text)
            print(f"[DEBUG] Parsed JSON request: {request}")
            
            response = self.handle_request(request)
            print(f"[DEBUG] Generated response: {response}")
            
            response_bytes = json.dumps(response).encode('utf-8')
            print(f"[DEBUG] Response bytes length: {len(response_bytes)}")
            
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(response_bytes)))
            self.end_headers()
            self.wfile.write(response_bytes)
            print(f"[DEBUG] Response sent successfully")
                
        except Exception as e:
            print(f"[DEBUG] Exception in do_POST: {e}")
            import traceback
            traceback.print_exc()
            
            error_response = {
                "jsonrpc": "2.0",
                "id": "unknown",
                "error": {
                    "code": -32603,
                    "message": f"Internal error: {str(e)}"
                }
            }
            error_bytes = json.dumps(error_response).encode('utf-8')
            self.send_response(500)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(error_bytes)))
            self.end_headers()
            self.wfile.write(error_bytes)
            print(f"[DEBUG] Error response sent")
    
    def handle_request(self, request: Dict[str, Any]) -> Dict[str, Any]:
        """Handle JSON-RPC request and return response."""
        method = request.get("method")
        params = request.get("params", {})
        request_id = request.get("id")
        
        if method == "tools/list":
            return self.handle_tools_list(request_id)
        elif method == "tools/call":
            return self.handle_tools_call(request_id, params)
        else:
            return {
                "jsonrpc": "2.0",
                "id": request_id,
                "error": {
                    "code": -32601,
                    "message": "Method not found"
                }
            }
    
    def handle_tools_list(self, request_id: str) -> Dict[str, Any]:
        """Handle tools/list request."""
        tools = [
            {
                "name": "search",
                "description": "Search the web for information",
                "inputSchema": {
                    "type": "object",
                    "properties": {
                        "query": {
                            "type": "string",
                            "description": "Search query"
                        },
                        "limit": {
                            "type": "integer",
                            "description": "Maximum number of results",
                            "default": 5
                        }
                    },
                    "required": ["query"]
                }
            },
            {
                "name": "ping",
                "description": "Simple ping tool to test connectivity",
                "inputSchema": {
                    "type": "object",
                    "properties": {},
                    "required": []
                }
            },
            {
                "name": "fetch_url",
                "description": "Fetch content from a URL",
                "inputSchema": {
                    "type": "object",
                    "properties": {
                        "url": {
                            "type": "string",
                            "description": "URL to fetch"
                        }
                    },
                    "required": ["url"]
                }
            }
        ]
        
        return {
            "jsonrpc": "2.0",
            "id": request_id,
            "result": {
                "tools": tools
            }
        }
    
    def handle_tools_call(self, request_id: str, params: Dict[str, Any]) -> Dict[str, Any]:
        """Handle tools/call request."""
        tool_name = params.get("name")
        arguments = params.get("arguments", {})
        
        if tool_name == "search":
            query = arguments.get("query", "")
            limit = arguments.get("limit", 5)
            
            results = [
                f"Result 1: Search result for '{query}'",
                f"Result 2: Another result for '{query}'",
                f"Result 3: More information about '{query}'"
            ]
            
            content = [
                {
                    "type": "text",
                    "text": f"Search results for '{query}':\n" + "\n".join(results[:limit])
                }
            ]
            
            return {
                "jsonrpc": "2.0",
                "id": request_id,
                "result": {
                    "content": content,
                    "isError": False
                }
            }
            
        elif tool_name == "ping":
            content = [
                {
                    "type": "text",
                    "text": "pong"
                }
            ]
            
            return {
                "jsonrpc": "2.0",
                "id": request_id,
                "result": {
                    "content": content,
                    "isError": False
                }
            }
            
        elif tool_name == "fetch_url":
            url = arguments.get("url", "")
            
            if not url:
                return {
                    "jsonrpc": "2.0",
                    "id": request_id,
                    "result": {
                        "content": [
                            {
                                "type": "text",
                                "text": "Error: URL parameter is required"
                            }
                        ],
                        "isError": True
                    }
                }
            
            content = [
                {
                    "type": "text",
                    "text": f"Mock content fetched from {url}"
                }
            ]
            
            return {
                "jsonrpc": "2.0",
                "id": request_id,
                "result": {
                    "content": content,
                    "isError": False
                }
            }
            
        else:
            return {
                "jsonrpc": "2.0",
                "id": request_id,
                "error": {
                    "code": -32602,
                    "message": f"Unknown tool: {tool_name}"
                }
            }
    
    def log_message(self, format, *args):
        """Override to suppress default logging."""
        pass

def health_check():
    """Simple health check endpoint."""
    return {"status": "healthy", "timestamp": time.time()}

def run_server(port=9011):
    """Run the mock MCP server."""
    server_address = ('', port)
    httpd = HTTPServer(server_address, MockMCPServer)
    print(f"Mock MCP Server running on port {port}")
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down server...")
        httpd.shutdown()

if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 9011
    run_server(port)
