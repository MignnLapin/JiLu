package com.mignnlapin.jilu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import com.mignnlapin.jilu.util.Geo
import com.mignnlapin.jilu.util.GeoPoint

private class MapHolder {
    var polyline: Polyline? = null
    var startMarker: Marker? = null
    var endMarker: Marker? = null
    var currentMarker: Marker? = null
    var fitted = false
    var lastPointCount = -1
    var lastBuildAt = 0L
}

@Composable
fun TrackMap(
    points: List<GeoPoint>,
    current: GeoPoint?,
    apiKey: String,
    onRequestKey: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (apiKey.isBlank()) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("未设置高德地图 Key", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRequestKey) { Text("填写 Key") }
            }
        }
        return
    }

    key(apiKey) {
        val holder = remember { MapHolder() }
        val lifecycleOwner = LocalLifecycleOwner.current
        val mapViewRef = remember { arrayOfNulls<TextureMapView>(1) }

        AndroidView(
            modifier = modifier,
            factory = { context ->
                MapsInitializer.setApiKey(apiKey)
                TextureMapView(context).apply {
                    onCreate(null)
                    map?.uiSettings?.apply {
                        isZoomControlsEnabled = false
                        isCompassEnabled = true
                        isScaleControlsEnabled = true
                        isMyLocationButtonEnabled = false
                    }
                    setOnTouchListener { view, _ ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        false
                    }
                }.also { mapView ->
                    mapViewRef[0] = mapView
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> mapView.onResume()
                            Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    mapView.tag = observer
                }
            },
            update = { mapView ->
                val map = mapView.map ?: return@AndroidView
                if (points.isEmpty()) return@AndroidView

                val now = System.currentTimeMillis()
                val shouldRebuild = holder.polyline == null ||
                        points.size < holder.lastPointCount ||
                        now - holder.lastBuildAt > 2500

                if (shouldRebuild) {
                    holder.lastPointCount = points.size
                    holder.lastBuildAt = now
                    val latLngs = points.map {
                        val gcj = Geo.wgs84ToGcj02(it.lat, it.lng)
                        LatLng(gcj.first, gcj.second)
                    }

                    holder.polyline?.remove()
                    if (latLngs.size > 1) {
                        holder.polyline = map.addPolyline(
                            PolylineOptions().addAll(latLngs).width(10f).color(0xFF1E88E5.toInt())
                        )
                    }

                    holder.startMarker?.remove()
                    holder.startMarker = map.addMarker(
                        com.amap.api.maps.model.MarkerOptions()
                            .position(latLngs.first())
                            .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
                    )

                    holder.endMarker?.remove()
                    if (latLngs.size > 1) {
                        holder.endMarker = map.addMarker(
                            com.amap.api.maps.model.MarkerOptions()
                                .position(latLngs.last())
                                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
                        )
                    }

                    if (!holder.fitted) {
                        holder.fitted = true
                        if (latLngs.size == 1) {
                            map.moveCamera(CameraUpdateFactory.newLatLngZoom(latLngs.first(), 16f))
                        } else {
                            val bounds = LatLngBounds.Builder()
                            latLngs.forEach { bounds.include(it) }
                            map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 120))
                        }
                    }
                }

                if (current != null) {
                    val gcj = Geo.wgs84ToGcj02(current.lat, current.lng)
                    val position = LatLng(gcj.first, gcj.second)
                    if (holder.currentMarker == null) {
                        holder.currentMarker = map.addMarker(
                            com.amap.api.maps.model.MarkerOptions()
                                .position(position)
                                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
                        )
                    } else {
                        holder.currentMarker?.position = position
                    }
                }
            }
        )

        DisposableEffect(Unit) {
            onDispose {
                mapViewRef[0]?.let { view ->
                    (view.tag as? LifecycleEventObserver)?.let {
                        lifecycleOwner.lifecycle.removeObserver(it)
                    }
                    view.onDestroy()
                }
            }
        }
    }
}
