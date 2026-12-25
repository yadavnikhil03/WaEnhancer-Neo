package com.wmods.wppenhacer.ui.fragments.base

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.wmods.wppenhacer.databinding.BaseFragmentBinding

open class BaseFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = BaseFragmentBinding.inflate(inflater, container, false).root
}
