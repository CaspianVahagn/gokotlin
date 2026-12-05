package gokotlin.intellij

import com.intellij.execution.ExecutionException
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project

/** A tool (gokt, go, dlv) was not found: the message names it, the places searched and the fix (P-94). */
class GoktToolMissingException(message: String) : ExecutionException(message) {
    companion object {
        /** One balloon with an "Open Settings" action; call on the EDT. */
        fun notify(project: Project, message: String) {
            NotificationGroupManager.getInstance().getNotificationGroup("gokotlin")
                .createNotification("gokotlin: tool not found", message.replace("\n", "<br>"), NotificationType.ERROR)
                .addAction(NotificationAction.createSimpleExpiring("Open Settings") {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, GoktSettingsConfigurable::class.java)
                })
                .notify(project)
        }
    }
}
