package io.github.hazymorning.malu.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API
import com.android.tools.lint.detector.api.Issue

class MaluIssueRegistry : IssueRegistry() {
    override val issues: List<Issue> = listOf(DistanceDetector.ISSUE, HardcodedTextDetector.ISSUE)
    override val api: Int = CURRENT_API
    override val minApi: Int = 10
    override val vendor: Vendor = Vendor(vendorName = "Malu")
}
