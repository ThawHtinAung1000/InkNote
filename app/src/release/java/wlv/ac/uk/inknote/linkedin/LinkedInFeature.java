package wlv.ac.uk.inknote.linkedin;

import androidx.fragment.app.Fragment;
import wlv.ac.uk.inknote.databinding.FragmentEditorBinding;
import wlv.ac.uk.inknote.databinding.FragmentPublishingAccountBinding;
import wlv.ac.uk.inknote.ui.editor.EditorViewModel;

/** Release builds contain no LinkedIn token storage, networking, or publishing implementation. */
public final class LinkedInFeature {
    private LinkedInFeature() { }
    public static void bindAccount(Fragment fragment, FragmentPublishingAccountBinding binding) { }
    public static void bindEditor(Fragment fragment, FragmentEditorBinding binding, EditorViewModel model) { }
}
