package eus.busdonostia.app.ui.alerts

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertRule

/** Destino del aviso o `Cualquier destino`. */
@Composable
fun alertDestination(rule: AlertRule): String = rule.destination ?: stringResource(R.string.alert_any_destination)
