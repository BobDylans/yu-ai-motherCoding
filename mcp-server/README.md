# MCP Server for File Operations

This is a simple MCP (Model Context Protocol) server that provides file operation capabilities.

## Purpose

Demonstrate the difference between:
- **Tools**: Direct in-process method calls
- **MCP**: Cross-process protocol-based communication

## Installation

```bash
npm install
```

## Usage

```bash
npm start
```

The server will start and listen on stdio for MCP protocol messages.

## Available Tools

1. **mcp_write_file**: Write content to a file
2. **mcp_read_file**: Read content from a file
3. **mcp_delete_file**: Delete a file

## Architecture

```
Java Application (MCP Client)
    ↓ (stdio communication)
Node.js MCP Server
    ↓ (file system operations)
Local File System
```
