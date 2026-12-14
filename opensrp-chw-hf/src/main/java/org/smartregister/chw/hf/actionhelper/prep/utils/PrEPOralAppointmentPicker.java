package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.interfaces.JsonApi;

import org.joda.time.DateTimeConstants;
import org.joda.time.LocalDate;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.function.Consumer;

/** Month picker for the ordinary oral PrEP appointment field. Other dates use Native Form. */
public final class PrEPOralAppointmentPicker extends PrEPActualDatePicker {
    private final JsonApi api;
    private final Locale locale;
    private final ResourceBundle copy;

    public PrEPOralAppointmentPicker(JsonApi api, Locale locale, ResourceBundle copy) {
        super(PrEPDispensing.DATE, () -> PrEPOralDispensingInputs.clinicDay(api),
                copy.getString(PrEPOralSupply.FUTURE_ERROR));
        this.api = api;
        this.locale = locale;
        this.copy = copy;
    }

    @Override
    protected void showDatePickerDialog(Activity activity, DatePickerDialog dialog, MaterialEditText input) {
        if (!PrEPSuppliedAppointment.DATE_FIELD.equals(input.getTag(R.id.key))) {
            super.showDatePickerDialog(activity, dialog, input);
            return;
        }
        PrEPAppointmentWindow window = PrEPOralDispensingInputs.currentWindow(api);
        if (window != null) {
            new CalendarDialog(activity, window, locale, copy, selectedDay(input), day -> {
                PrEPAppointmentWindow current = PrEPOralDispensingInputs.currentWindow(api);
                if (current != null && current.allows(day)) {
                    input.setTag(R.id.locale_independent_value, PrEPSuppliedAppointment.format(day));
                    input.setText(displayDay(day, copy));
                    input.setError(null);
                }
            }).show();
        }
    }

    static LocalDate selectedDay(EditText input) {
        Object stored = input.getTag(R.id.locale_independent_value);
        return stored instanceof String ? PrEPScreeningHivHistory.parseFormDate((String) stored) : null;
    }

    static String displayDay(LocalDate day, ResourceBundle copy) {
        return copy.getString("prep_calendar_weekdays").split("/")[day.getDayOfWeek() - 1]
                + ", " + PrEPSuppliedAppointment.format(day);
    }

    private static final class CalendarDialog {
        private final Context context;
        private final PrEPAppointmentWindow window;
        private final Locale locale;
        private final ResourceBundle copy;
        private final Consumer<LocalDate> onConfirm;
        private final TextView monthLabel;
        private final LinearLayout weeks;
        private final AlertDialog dialog;
        private LocalDate month;
        private LocalDate selection;
        private Button selectedButton;

        CalendarDialog(Activity activity, PrEPAppointmentWindow window, Locale locale,
                       ResourceBundle copy, LocalDate saved, Consumer<LocalDate> onConfirm) {
            this.window = window;
            this.locale = locale;
            this.copy = copy;
            this.onConfirm = onConfirm;
            month = window.getEarliestDate().withDayOfMonth(1);
            selection = window.allows(saved) ? saved : null;

            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            context = builder.getContext();
            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(8), 0, dp(8), 0);

            LinearLayout navigation = row();
            navigation.addView(monthButton("‹", "prep_calendar_previous_month", -1), dp(48), dp(48));
            monthLabel = label("");
            monthLabel.setTypeface(null, Typeface.BOLD);
            navigation.addView(monthLabel, new LinearLayout.LayoutParams(0, dp(48), 1));
            navigation.addView(monthButton("›", "prep_calendar_next_month", 1), dp(48), dp(48));
            content.addView(navigation);

            LinearLayout weekdays = row();
            for (String weekday : copy.getString("prep_calendar_weekdays").split("/")) {
                weekdays.addView(label(weekday), cell(28));
            }
            content.addView(weekdays);

            weeks = new LinearLayout(context);
            weeks.setOrientation(LinearLayout.VERTICAL);
            content.addView(weeks);
            dialog = builder.setTitle(copy.getString("prep_initiation_next_visit_date"))
                    .setView(content)
                    .setNegativeButton(copy.getString("prep_calendar_cancel"), null)
                    .setPositiveButton(android.R.string.ok, (ignored, which) -> this.onConfirm.accept(selection))
                    .create();
        }

        void show() {
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(selection != null);
            renderMonth();
        }

        private Button monthButton(String symbol, String key, int offset) {
            Button button = button(symbol);
            button.setContentDescription(copy.getString(key));
            button.setTextSize(24);
            button.setOnClickListener(view -> {
                month = month.plusMonths(offset);
                renderMonth();
            });
            return button;
        }

        private void renderMonth() {
            monthLabel.setText(month.toString("MMMM yyyy", locale));
            weeks.removeAllViews();
            selectedButton = null;
            int leading = month.getDayOfWeek() - 1;
            int length = month.dayOfMonth().getMaximumValue();
            for (int week = 0; week < leading + length; week += 7) {
                LinearLayout row = row();
                for (int column = 0; column < 7; column++) {
                    int number = week + column - leading + 1;
                    row.addView(number < 1 || number > length ? new TextView(context)
                            : dayButton(month.withDayOfMonth(number)), cell(40));
                }
                weeks.addView(row);
            }
        }

        private Button dayButton(LocalDate day) {
            Button button = button(Integer.toString(day.getDayOfMonth()));
            button.setContentDescription(displayDay(day, copy));
            boolean allowed = window.allows(day);
            button.setEnabled(allowed);
            if (!allowed) {
                button.setTextColor(Color.GRAY);
            } else if (day.getDayOfWeek() >= DateTimeConstants.SATURDAY) {
                button.setTextColor(0xFFB71C1C);
            }
            setSelected(button, day.equals(selection));
            if (button.isSelected()) {
                selectedButton = button;
            }
            if (allowed) {
                button.setOnClickListener(view -> {
                    if (selectedButton != null) {
                        setSelected(selectedButton, false);
                    }
                    selection = day;
                    selectedButton = button;
                    setSelected(button, true);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                });
            }
            return button;
        }

        private void setSelected(Button button, boolean selected) {
            button.setSelected(selected);
            button.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            GradientDrawable background = new GradientDrawable();
            background.setColor(selected ? 0xFFD8ECF7 : Color.TRANSPARENT);
            background.setCornerRadius(dp(6));
            button.setBackground(background);
        }

        private Button button(String text) {
            Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
            button.setText(text);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            button.setPadding(0, 0, 0, 0);
            return button;
        }

        private TextView label(String text) {
            TextView label = new TextView(context);
            label.setGravity(Gravity.CENTER);
            label.setText(text);
            return label;
        }

        private LinearLayout row() {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            return row;
        }

        private LinearLayout.LayoutParams cell(int height) {
            return new LinearLayout.LayoutParams(0, dp(height), 1);
        }

        private int dp(int value) {
            return Math.round(value * context.getResources().getDisplayMetrics().density);
        }
    }
}
