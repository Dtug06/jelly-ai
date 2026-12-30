ALTER TABLE offline_call
 ADD COLUMN observed_output integer CHECK(observed_output BETWEEN 0 AND 2000),
 ADD CONSTRAINT verified_output_matches_observation CHECK(output_bytes=observed_output);
