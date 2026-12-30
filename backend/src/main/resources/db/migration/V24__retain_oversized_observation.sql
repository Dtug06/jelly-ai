-- Observations can exceed the cap. Verified output_bytes remains limited to 2000.
ALTER TABLE offline_call
 DROP CONSTRAINT offline_call_observed_output_check,
 ADD CONSTRAINT observed_length_nonnegative CHECK(observed_output>=0);
