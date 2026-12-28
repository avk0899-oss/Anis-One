package ai.anis.one

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

// Google test banner. Replace with the production AdMob unit only after app registration.
@Composable
fun BannerAd() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MobileAds.initialize(context) }
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(60.dp),
        factory = { viewContext ->
            AdView(viewContext).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = "ca-app-pub-3940256099942544/6300978111"
                loadAd(AdRequest.Builder().build())
            }
        }
    )
}
