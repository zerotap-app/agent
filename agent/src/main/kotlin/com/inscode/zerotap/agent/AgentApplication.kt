package com.inscode.zerotap.agent

import android.app.Application
import com.inscode.zerotap.agent.BuildConfig
import com.inscode.zerotap.agent.accessibility.ScreenReaderPreferences
import com.inscode.zerotap.agent.mcp.CompanionMcpTools
import com.inscode.zerotap.agent.mcp.McpHttpServer
import com.inscode.zerotap.agent.mcp.McpServerManager
import com.inscode.zerotap.agent.mcp.McpServerPreferences
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.ToolPreferences
import timber.log.Timber

/**
 * Application class for the companion agent app.
 * Initializes Timber logging for debug builds.
 */
class AgentApplication : Application() {

    lateinit var toolRegistry: CompanionToolRegistry
        private set

    lateinit var mcpPreferences: McpServerPreferences
        private set

    lateinit var mcpServer: McpHttpServer
        private set

    lateinit var mcpServerManager: McpServerManager
        private set

    lateinit var toolPreferences: ToolPreferences
        private set

    lateinit var screenReaderPreferences: ScreenReaderPreferences
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        toolRegistry = CompanionToolRegistry()
        toolPreferences = ToolPreferences(this)
        screenReaderPreferences = ScreenReaderPreferences(this)
        mcpPreferences = McpServerPreferences(this)
        mcpServer = McpHttpServer(mcpPreferences, CompanionMcpTools(toolRegistry, mcpPreferences))
        mcpServerManager = McpServerManager(this, mcpPreferences, mcpServer)
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }

    companion object {
        lateinit var instance: AgentApplication
            private set
    }
}
