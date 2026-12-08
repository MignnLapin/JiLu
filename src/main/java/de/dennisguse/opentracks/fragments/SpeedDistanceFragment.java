package de.dennisguse.opentracks.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.dennisguse.opentracks.R;
import de.dennisguse.opentracks.data.ContentProviderUtils;
import de.dennisguse.opentracks.data.TrackPointIterator;
import de.dennisguse.opentracks.data.models.Track;
import de.dennisguse.opentracks.data.models.TrackPoint;
import de.dennisguse.opentracks.databinding.FragmentSpeedDistanceBinding;

/**
 * Shows the distance covered within a selectable speed range.
 */
public class SpeedDistanceFragment extends Fragment {

    private static final String TRACK_ID_KEY = "trackId";
    private static final int MAX_BUCKET = 150;

    public static SpeedDistanceFragment newInstance(Track.Id trackId) {
        Bundle bundle = new Bundle();
        bundle.putParcelable(TRACK_ID_KEY, trackId);

        SpeedDistanceFragment fragment = new SpeedDistanceFragment();
        fragment.setArguments(bundle);
        return fragment;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private FragmentSpeedDistanceBinding viewBinding;

    private Track.Id trackId;

    private double[] bucketMeters = new double[MAX_BUCKET + 1];
    private double totalMeters = 0;
    private int sliderMax = 30;
    private boolean loading = true;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            trackId = getArguments().getParcelable(TRACK_ID_KEY);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        viewBinding = FragmentSpeedDistanceBinding.inflate(inflater, container, false);
        return viewBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewBinding.speedDistanceSlider.addOnChangeListener((slider, value, fromUser) -> render());
        viewBinding.speedDistanceRange.setText(R.string.map_track_loading);

        if (trackId != null) {
            loadTrack();
        }
    }

    private void loadTrack() {
        ContentProviderUtils contentProviderUtils = new ContentProviderUtils(requireContext());
        executor.execute(() -> {
            double[] buckets = new double[MAX_BUCKET + 1];
            double total = 0;
            int observedMax = 0;

            TrackPoint previous = null;
            try (TrackPointIterator iterator = contentProviderUtils.getTrackPointLocationIterator(trackId, null)) {
                while (iterator.hasNext()) {
                    TrackPoint trackPoint = iterator.next();

                    if (trackPoint.isSegmentManualStart() || trackPoint.isSegmentManualEnd()
                            || trackPoint.getType() == TrackPoint.Type.SEGMENT_START_AUTOMATIC
                            || trackPoint.getType() == TrackPoint.Type.IDLE) {
                        previous = null;
                        continue;
                    }

                    if (!trackPoint.hasLocation()) {
                        continue;
                    }

                    if (previous != null) {
                        long dtMillis = trackPoint.getTime().toEpochMilli() - previous.getTime().toEpochMilli();
                        if (dtMillis >= 200 && dtMillis <= 60000) {
                            double meters = previous.getLocation().distanceTo(trackPoint.getLocation());
                            if (meters >= 0 && meters <= 1000) {
                                double kmh = meters / 1000.0 / (dtMillis / 3600000.0);
                                int bucket = (int) Math.floor(kmh);
                                if (bucket < 0) {
                                    bucket = 0;
                                }
                                if (bucket > MAX_BUCKET) {
                                    bucket = MAX_BUCKET;
                                }
                                buckets[bucket] += meters;
                                total += meters;
                                observedMax = Math.max(observedMax, bucket);
                            }
                        }
                    }
                    previous = trackPoint;
                }
            } catch (Exception ignored) {
            }

            final double[] resultBuckets = buckets;
            final double resultTotal = total;
            final int resultMax = Math.max(10, Math.min(MAX_BUCKET, observedMax + 1));

            if (isAdded()) {
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || viewBinding == null) {
                        return;
                    }
                    bucketMeters = resultBuckets;
                    totalMeters = resultTotal;
                    sliderMax = resultMax;
                    loading = false;
                    setupSlider();
                });
            }
        });
    }

    private void setupSlider() {
        if (totalMeters <= 0) {
            viewBinding.speedDistanceRange.setText(R.string.map_no_points);
            viewBinding.speedDistanceValue.setText("");
            viewBinding.speedDistanceSlider.setEnabled(false);
            viewBinding.speedDistanceMinLabel.setText("");
            viewBinding.speedDistanceMaxLabel.setText("");
            viewBinding.speedDistanceTotal.setText("");
            return;
        }

        viewBinding.speedDistanceSlider.setEnabled(true);
        viewBinding.speedDistanceSlider.setValueFrom(0f);
        viewBinding.speedDistanceSlider.setValueTo(sliderMax);
        viewBinding.speedDistanceSlider.setStepSize(1f);
        viewBinding.speedDistanceSlider.setValues(0f, (float) sliderMax);

        viewBinding.speedDistanceMinLabel.setText(getString(R.string.speed_distance_label, 0));
        viewBinding.speedDistanceMaxLabel.setText(getString(R.string.speed_distance_label, sliderMax));
        viewBinding.speedDistanceTotal.setText(getString(R.string.speed_distance_total, formatKilometers(totalMeters)));

        render();
    }

    private void render() {
        if (loading || viewBinding == null || totalMeters <= 0) {
            return;
        }

        List<Float> values = viewBinding.speedDistanceSlider.getValues();
        int low = Math.round(values.get(0));
        int high = Math.round(values.get(1));

        double meters = 0;
        for (int bucket = low; bucket <= high; bucket++) {
            if (bucket == high && high < sliderMax) {
                // The upper bound is exclusive unless it is the maximum.
                break;
            }
            meters += bucketMeters[bucket];
        }

        if (low == 0 && high >= sliderMax) {
            viewBinding.speedDistanceRange.setText(R.string.speed_distance_all_range);
        } else if (high >= sliderMax) {
            viewBinding.speedDistanceRange.setText(getString(R.string.speed_distance_above_range, low));
        } else {
            viewBinding.speedDistanceRange.setText(getString(R.string.speed_distance_between_range, low, high));
        }

        int percent = totalMeters <= 0 ? 0 : (int) Math.round(meters * 100.0 / totalMeters);
        viewBinding.speedDistanceValue.setText(getString(R.string.speed_distance_value, formatKilometers(meters), percent));
    }

    private String formatKilometers(double meters) {
        return String.format(Locale.getDefault(), "%.2f", meters / 1000.0);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        viewBinding = null;
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
