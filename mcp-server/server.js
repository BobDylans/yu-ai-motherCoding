import { Server } from "@modelcontextprotocol/sdk/server/index.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import {
  CallToolRequestSchema,
  ListToolsRequestSchema,
} from "@modelcontextprotocol/sdk/types.js";
import fs from "fs";
import path from "path";

/**
 * Simple MCP Server for file operations
 * Demonstrates the difference between Tools and MCP
 */
const server = new Server(
  {
    name: "file-operations-mcp",
    version: "1.0.0",
  },
  {
    capabilities: {
      tools: {},
    },
  }
);

// Define available tools
const tools = [
  {
    name: "mcp_write_file",
    description: "Write content to a file (MCP version)",
    inputSchema: {
      type: "object",
      properties: {
        filePath: {
          type: "string",
          description: "The path where the file should be written",
        },
        content: {
          type: "string",
          description: "The content to write to the file",
        },
      },
      required: ["filePath", "content"],
    },
  },
  {
    name: "mcp_read_file",
    description: "Read content from a file (MCP version)",
    inputSchema: {
      type: "object",
      properties: {
        filePath: {
          type: "string",
          description: "The path of the file to read",
        },
      },
      required: ["filePath"],
    },
  },
  {
    name: "mcp_delete_file",
    description: "Delete a file (MCP version)",
    inputSchema: {
      type: "object",
      properties: {
        filePath: {
          type: "string",
          description: "The path of the file to delete",
        },
      },
      required: ["filePath"],
    },
  },
];

// Handle tool list request
server.setRequestHandler(ListToolsRequestSchema, async () => {
  return { tools };
});

// Handle tool execution request
server.setRequestHandler(CallToolRequestSchema, async (request) => {
  const { name, arguments: args } = request.params;

  try {
    switch (name) {
      case "mcp_write_file": {
        const { filePath, content } = args;
        const dir = path.dirname(filePath);
        
        // Create directory if it doesn't exist
        if (!fs.existsSync(dir)) {
          fs.mkdirSync(dir, { recursive: true });
        }
        
        // Write file
        fs.writeFileSync(filePath, content, "utf-8");
        
        return {
          content: [
            {
              type: "text",
              text: `✅ MCP: File written successfully to ${filePath}`,
            },
          ],
        };
      }

      case "mcp_read_file": {
        const { filePath } = args;
        
        if (!fs.existsSync(filePath)) {
          return {
            content: [
              {
                type: "text",
                text: `❌ MCP: File not found: ${filePath}`,
              },
            ],
            isError: true,
          };
        }
        
        const content = fs.readFileSync(filePath, "utf-8");
        
        return {
          content: [
            {
              type: "text",
              text: `✅ MCP: File read successfully\nContent:\n${content}`,
            },
          ],
        };
      }

      case "mcp_delete_file": {
        const { filePath } = args;
        
        if (!fs.existsSync(filePath)) {
          return {
            content: [
              {
                type: "text",
                text: `❌ MCP: File not found: ${filePath}`,
              },
            ],
            isError: true,
          };
        }
        
        fs.unlinkSync(filePath);
        
        return {
          content: [
            {
              type: "text",
              text: `✅ MCP: File deleted successfully: ${filePath}`,
            },
          ],
        };
      }

      default:
        return {
          content: [
            {
              type: "text",
              text: `❌ Unknown tool: ${name}`,
            },
          ],
          isError: true,
        };
    }
  } catch (error) {
    return {
      content: [
        {
          type: "text",
          text: `❌ MCP Error: ${error.message}`,
        },
      ],
      isError: true,
    };
  }
});

// Start the server
async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
  console.error("MCP Server started successfully");
}

main().catch((error) => {
  console.error("Failed to start MCP Server:", error);
  process.exit(1);
});
