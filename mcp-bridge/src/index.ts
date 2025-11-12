import express from 'express';
import cors from 'cors';
import { spawn, ChildProcess } from 'child_process';
import { EventEmitter } from 'events';

interface JSONRPCRequest {
  jsonrpc: '2.0';
  id: string | number;
  method: string;
  params?: any;
}

interface JSONRPCResponse {
  jsonrpc: '2.0';
  id: string | number;
  result?: any;
  error?: {
    code: number;
    message: string;
    data?: any;
  };
}

class MCPServerBridge extends EventEmitter {
  private serverProcess: ChildProcess | null = null;
  private isInitialized = false;
  private pendingRequests = new Map<string | number, {
    resolve: (value: any) => void;
    reject: (error: any) => void;
    timeout: NodeJS.Timeout;
  }>();

  constructor(private serverCommand: string, private serverArgs: string[] = []) {
    super();
  }

  async start(): Promise<void> {
    console.log('Starting MCP server bridge...');
    
    // Launch the MCP server as subprocess
    this.serverProcess = spawn(this.serverCommand, this.serverArgs, {
      stdio: ['pipe', 'pipe', 'pipe'],
      env: { ...process.env }
    });

    if (!this.serverProcess.stdin || !this.serverProcess.stdout) {
      throw new Error('Failed to create MCP server process');
    }

    // Handle stdout (MCP responses)
    this.serverProcess.stdout.on('data', (data: Buffer) => {
      const messages = data.toString().split('\n').filter(line => line.trim());
      
      for (const message of messages) {
        try {
          const response: JSONRPCResponse = JSON.parse(message);
          this.handleResponse(response);
        } catch (error) {
          console.error('Failed to parse MCP response:', message, error);
        }
      }
    });

    // Handle stderr (logging)
    this.serverProcess.stderr?.on('data', (data: Buffer) => {
      console.log('MCP Server stderr:', data.toString());
    });

    // Handle process exit
    this.serverProcess.on('exit', (code) => {
      console.log(`MCP server process exited with code ${code}`);
      this.serverProcess = null;
      this.isInitialized = false;
    });

    // Handle process error
    this.serverProcess.on('error', (error) => {
      console.error('MCP server process error:', error);
      this.emit('error', error);
    });

    // Initialize the MCP server
    await this.initialize();
  }

  private async initialize(): Promise<void> {
    const initRequest: JSONRPCRequest = {
      jsonrpc: '2.0',
      id: 'init',
      method: 'initialize',
      params: {
        protocolVersion: '2024-11-05',
        capabilities: {
          tools: {}
        },
        clientInfo: {
          name: 'llm4s-tripper-bridge',
          version: '1.0.0'
        }
      }
    };

    const response = await this.sendRequest(initRequest);
    console.log('MCP server initialized:', response);
    this.isInitialized = true;

    // Send initialized notification
    const initializedNotification = {
      jsonrpc: '2.0',
      method: 'notifications/initialized'
    };
    this.sendNotification(initializedNotification);
  }

  private handleResponse(response: JSONRPCResponse): void {
    const pending = this.pendingRequests.get(response.id);
    if (pending) {
      clearTimeout(pending.timeout);
      this.pendingRequests.delete(response.id);
      
      if (response.error) {
        pending.reject(new Error(`MCP Error ${response.error.code}: ${response.error.message}`));
      } else {
        pending.resolve(response.result);
      }
    } else {
      console.log('Received unsolicited response:', response);
    }
  }

  async sendRequest(request: JSONRPCRequest): Promise<any> {
    return new Promise((resolve, reject) => {
      if (!this.serverProcess?.stdin) {
        reject(new Error('MCP server process not available'));
        return;
      }

      const timeout = setTimeout(() => {
        this.pendingRequests.delete(request.id);
        reject(new Error(`Request timeout for ${request.method}`));
      }, 30000); // 30 second timeout

      this.pendingRequests.set(request.id, { resolve, reject, timeout });

      const message = JSON.stringify(request) + '\n';
      this.serverProcess.stdin.write(message);
    });
  }

  private sendNotification(notification: any): void {
    if (!this.serverProcess?.stdin) {
      console.error('MCP server process not available for notification');
      return;
    }

    const message = JSON.stringify(notification) + '\n';
    this.serverProcess.stdin.write(message);
  }

  async listTools(): Promise<any> {
    const request: JSONRPCRequest = {
      jsonrpc: '2.0',
      id: `list_tools_${Date.now()}`,
      method: 'tools/list'
    };

    return this.sendRequest(request);
  }

  async callTool(name: string, arguments: any): Promise<any> {
    const request: JSONRPCRequest = {
      jsonrpc: '2.0',
      id: `call_tool_${Date.now()}`,
      method: 'tools/call',
      params: {
        name,
        arguments
      }
    };

    return this.sendRequest(request);
  }

  async stop(): Promise<void> {
    if (this.serverProcess) {
      console.log('Stopping MCP server bridge...');
      this.serverProcess.kill();
      this.serverProcess = null;
      this.isInitialized = false;
    }
  }
}

// Create Express server
const app = express();
app.use(cors());
app.use(express.json());

// Initialize bridge
const bridge = new MCPServerBridge('npx', ['@openbnb/mcp-server-airbnb']);

// MCP endpoint
app.post('/mcp', async (req, res) => {
  try {
    const request: JSONRPCRequest = req.body;
    
    if (!request.jsonrpc || !request.method) {
      return res.status(400).json({
        jsonrpc: '2.0',
        id: request.id,
        error: {
          code: -32600,
          message: 'Invalid Request'
        }
      });
    }

    console.log('Bridge received request:', request.method);

    let result;
    switch (request.method) {
      case 'tools/list':
        result = await bridge.listTools();
        break;
      case 'tools/call':
        result = await bridge.callTool(request.params?.name, request.params?.arguments);
        break;
      default:
        return res.status(400).json({
          jsonrpc: '2.0',
          id: request.id,
          error: {
            code: -32601,
            message: 'Method not found'
          }
        });
    }

    const response: JSONRPCResponse = {
      jsonrpc: '2.0',
      id: request.id,
      result
    };

    res.json(response);
  } catch (error) {
    console.error('Bridge error:', error);
    const response: JSONRPCResponse = {
      jsonrpc: '2.0',
      id: req.body?.id,
      error: {
        code: -32603,
        message: 'Internal error',
        data: error instanceof Error ? error.message : String(error)
      }
    };
    res.status(500).json(response);
  }
});

// Health check endpoint
app.get('/health', (req, res) => {
  res.json({ status: 'ok', bridge: bridge['isInitialized'] });
});

// Start server
const PORT = process.env.PORT || 9011;

async function startServer() {
  try {
    await bridge.start();
    app.listen(PORT, () => {
      console.log(`MCP Bridge server running on port ${PORT}`);
      console.log(`Health check: http://localhost:${PORT}/health`);
      console.log(`MCP endpoint: http://localhost:${PORT}/mcp`);
    });
  } catch (error) {
    console.error('Failed to start bridge server:', error);
    process.exit(1);
  }
}

// Graceful shutdown
process.on('SIGINT', async () => {
  console.log('Shutting down gracefully...');
  await bridge.stop();
  process.exit(0);
});

startServer().catch(console.error);
