package jez.lastfleetprotocol.prototype.ui.resources

import lastfleetprotocol.components.design.generated.resources.Res
import lastfleetprotocol.components.design.generated.resources.builder_angular
import lastfleetprotocol.components.design.generated.resources.builder_angular_thrust
import lastfleetprotocol.components.design.generated.resources.builder_area
import lastfleetprotocol.components.design.generated.resources.builder_armour_density
import lastfleetprotocol.components.design.generated.resources.builder_armour_hardness
import lastfleetprotocol.components.design.generated.resources.builder_cancel_creation
import lastfleetprotocol.components.design.generated.resources.builder_create_hull
import lastfleetprotocol.components.design.generated.resources.builder_create_keel
import lastfleetprotocol.components.design.generated.resources.builder_create_module
import lastfleetprotocol.components.design.generated.resources.builder_create_turret
import lastfleetprotocol.components.design.generated.resources.builder_ship_class
import lastfleetprotocol.components.design.generated.resources.builder_custom_items
import lastfleetprotocol.components.design.generated.resources.builder_default_facing
import lastfleetprotocol.components.design.generated.resources.builder_density
import lastfleetprotocol.components.design.generated.resources.builder_design_name
import lastfleetprotocol.components.design.generated.resources.builder_drag_forward
import lastfleetprotocol.components.design.generated.resources.builder_drag_lateral
import lastfleetprotocol.components.design.generated.resources.builder_drag_reverse
import lastfleetprotocol.components.design.generated.resources.builder_finish
import lastfleetprotocol.components.design.generated.resources.builder_fixed
import lastfleetprotocol.components.design.generated.resources.builder_flightworthy
import lastfleetprotocol.components.design.generated.resources.builder_lift
import lastfleetprotocol.components.design.generated.resources.builder_mass_exceeds_lift
import lastfleetprotocol.components.design.generated.resources.builder_no_keel
import lastfleetprotocol.components.design.generated.resources.builder_forward
import lastfleetprotocol.components.design.generated.resources.builder_forward_thrust
import lastfleetprotocol.components.design.generated.resources.builder_hull_pieces
import lastfleetprotocol.components.design.generated.resources.builder_keel_class
import lastfleetprotocol.components.design.generated.resources.builder_keel_lift
import lastfleetprotocol.components.design.generated.resources.builder_keel_no_options
import lastfleetprotocol.components.design.generated.resources.builder_keels
import lastfleetprotocol.components.design.generated.resources.builder_pick_keel_description
import lastfleetprotocol.components.design.generated.resources.builder_pick_keel_title
import lastfleetprotocol.components.design.generated.resources.builder_item_attributes
import lastfleetprotocol.components.design.generated.resources.builder_item_name
import lastfleetprotocol.components.design.generated.resources.builder_lateral
import lastfleetprotocol.components.design.generated.resources.builder_lateral_thrust
import lastfleetprotocol.components.design.generated.resources.builder_limited_rotation
import lastfleetprotocol.components.design.generated.resources.builder_load_design
import lastfleetprotocol.components.design.generated.resources.builder_load_error_decode_failed
import lastfleetprotocol.components.design.generated.resources.builder_load_error_duplicate_slot
import lastfleetprotocol.components.design.generated.resources.builder_load_error_invalid_design
import lastfleetprotocol.components.design.generated.resources.builder_load_error_missing_design
import lastfleetprotocol.components.design.generated.resources.builder_load_error_title
import lastfleetprotocol.components.design.generated.resources.builder_load_error_unsupported_format
import lastfleetprotocol.components.design.generated.resources.builder_mass
import lastfleetprotocol.components.design.generated.resources.builder_max_angle
import lastfleetprotocol.components.design.generated.resources.builder_max_hp
import lastfleetprotocol.components.design.generated.resources.builder_min_angle
import lastfleetprotocol.components.design.generated.resources.builder_module_bridge
import lastfleetprotocol.components.design.generated.resources.builder_module_main_engine
import lastfleetprotocol.components.design.generated.resources.builder_module_reactor
import lastfleetprotocol.components.design.generated.resources.builder_module_type
import lastfleetprotocol.components.design.generated.resources.builder_no_saved_designs
import lastfleetprotocol.components.design.generated.resources.builder_reverse
import lastfleetprotocol.components.design.generated.resources.builder_reverse_thrust
import lastfleetprotocol.components.design.generated.resources.builder_rotating
import lastfleetprotocol.components.design.generated.resources.builder_size_category
import lastfleetprotocol.components.design.generated.resources.builder_size_large
import lastfleetprotocol.components.design.generated.resources.builder_size_medium
import lastfleetprotocol.components.design.generated.resources.builder_duplicate
import lastfleetprotocol.components.design.generated.resources.builder_edit
import lastfleetprotocol.components.design.generated.resources.builder_export_design
import lastfleetprotocol.components.design.generated.resources.builder_export_item
import lastfleetprotocol.components.design.generated.resources.export_toast_bundle_collision
import lastfleetprotocol.components.design.generated.resources.export_toast_clipboard
import lastfleetprotocol.components.design.generated.resources.export_toast_error
import lastfleetprotocol.components.design.generated.resources.export_toast_new
import lastfleetprotocol.components.design.generated.resources.export_toast_overwrite
import lastfleetprotocol.components.design.generated.resources.builder_size_small
import lastfleetprotocol.components.design.generated.resources.builder_stats
import lastfleetprotocol.components.design.generated.resources.builder_systems
import lastfleetprotocol.components.design.generated.resources.builder_terminal_velocity
import lastfleetprotocol.components.design.generated.resources.builder_thrust
import lastfleetprotocol.components.design.generated.resources.builder_turn_rate
import lastfleetprotocol.components.design.generated.resources.builder_turrets
import lastfleetprotocol.components.design.generated.resources.builder_unlimited
import lastfleetprotocol.components.design.generated.resources.bullet_laser_green_10
import lastfleetprotocol.components.design.generated.resources.button_cancel
import lastfleetprotocol.components.design.generated.resources.button_continue
import lastfleetprotocol.components.design.generated.resources.button_exit
import lastfleetprotocol.components.design.generated.resources.button_new_game
import lastfleetprotocol.components.design.generated.resources.button_ok
import lastfleetprotocol.components.design.generated.resources.button_restart
import lastfleetprotocol.components.design.generated.resources.button_resume
import lastfleetprotocol.components.design.generated.resources.button_settings
import lastfleetprotocol.components.design.generated.resources.button_ship_builder
import lastfleetprotocol.components.design.generated.resources.desc_toggle_music
import lastfleetprotocol.components.design.generated.resources.desc_toggle_range_rings
import lastfleetprotocol.components.design.generated.resources.desc_toggle_sound_effects
import lastfleetprotocol.components.design.generated.resources.desc_toggle_turret_arcs
import lastfleetprotocol.components.design.generated.resources.game_defeat
import lastfleetprotocol.components.design.generated.resources.game_draw
import lastfleetprotocol.components.design.generated.resources.game_no_decision
import lastfleetprotocol.components.design.generated.resources.game_paused
import lastfleetprotocol.components.design.generated.resources.game_speed_fast
import lastfleetprotocol.components.design.generated.resources.game_speed_half
import lastfleetprotocol.components.design.generated.resources.game_speed_normal
import lastfleetprotocol.components.design.generated.resources.game_victory
import lastfleetprotocol.components.design.generated.resources.ic_add_2
import lastfleetprotocol.components.design.generated.resources.ic_back
import lastfleetprotocol.components.design.generated.resources.ic_delete
import lastfleetprotocol.components.design.generated.resources.ic_exit
import lastfleetprotocol.components.design.generated.resources.ic_menu
import lastfleetprotocol.components.design.generated.resources.ic_music_off
import lastfleetprotocol.components.design.generated.resources.ic_music_on
import lastfleetprotocol.components.design.generated.resources.ic_range_rings
import lastfleetprotocol.components.design.generated.resources.ic_turret_arcs
import lastfleetprotocol.components.design.generated.resources.ic_sound_effects_off
import lastfleetprotocol.components.design.generated.resources.ic_sound_effects_on
import lastfleetprotocol.components.design.generated.resources.ic_warning
import lastfleetprotocol.components.design.generated.resources.scenario_add_slot
import lastfleetprotocol.components.design.generated.resources.scenario_ai_toggle
import lastfleetprotocol.components.design.generated.resources.scenario_broken_slot_banner
import lastfleetprotocol.components.design.generated.resources.scenario_builder_landing_link
import lastfleetprotocol.components.design.generated.resources.scenario_builder_title
import lastfleetprotocol.components.design.generated.resources.scenario_enemy_team
import lastfleetprotocol.components.design.generated.resources.scenario_launch
import lastfleetprotocol.components.design.generated.resources.scenario_launch_disabled_hint
import lastfleetprotocol.components.design.generated.resources.scenario_load
import lastfleetprotocol.components.design.generated.resources.scenario_load_dialog_title
import lastfleetprotocol.components.design.generated.resources.scenario_minimap_empty
import lastfleetprotocol.components.design.generated.resources.scenario_name_label
import lastfleetprotocol.components.design.generated.resources.scenario_no_saved_scenarios
import lastfleetprotocol.components.design.generated.resources.test_scenarios_landing_link
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_title
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_player_admiral
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_enemy_admiral
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_launch
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_back
import lastfleetprotocol.components.design.generated.resources.admiral_auto
import lastfleetprotocol.components.design.generated.resources.admiral_passive
import lastfleetprotocol.components.design.generated.resources.admiral_random
import lastfleetprotocol.components.design.generated.resources.admiral_scripted
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_player_doctrine
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_enemy_doctrine
import lastfleetprotocol.components.design.generated.resources.scenario_launcher_intervention
import lastfleetprotocol.components.design.generated.resources.doctrine_none
import lastfleetprotocol.components.design.generated.resources.doctrine_assault
import lastfleetprotocol.components.design.generated.resources.doctrine_skirmish
import lastfleetprotocol.components.design.generated.resources.intervention_static
import lastfleetprotocol.components.design.generated.resources.intervention_active
import lastfleetprotocol.components.design.generated.resources.scenario_overwrite_confirm_message
import lastfleetprotocol.components.design.generated.resources.scenario_overwrite_confirm_title
import lastfleetprotocol.components.design.generated.resources.scenario_player_team
import lastfleetprotocol.components.design.generated.resources.scenario_remove_slot
import lastfleetprotocol.components.design.generated.resources.scenario_save
import lastfleetprotocol.components.design.generated.resources.scenario_use_demo_defaults
import lastfleetprotocol.components.design.generated.resources.scenario_x_position
import lastfleetprotocol.components.design.generated.resources.scenario_y_position
import lastfleetprotocol.components.design.generated.resources.command_order_ready
import lastfleetprotocol.components.design.generated.resources.command_order_assault
import lastfleetprotocol.components.design.generated.resources.command_order_attack_flank
import lastfleetprotocol.components.design.generated.resources.command_order_hold
import lastfleetprotocol.components.design.generated.resources.command_order_withdraw
import lastfleetprotocol.components.design.generated.resources.command_posture_orbit
import lastfleetprotocol.components.design.generated.resources.command_posture_chase
import lastfleetprotocol.components.design.generated.resources.command_posture_effective
import lastfleetprotocol.components.design.generated.resources.command_posture_close
import lastfleetprotocol.components.design.generated.resources.command_posture_movement_label
import lastfleetprotocol.components.design.generated.resources.command_posture_range_label
import lastfleetprotocol.components.design.generated.resources.command_flank_label
import lastfleetprotocol.components.design.generated.resources.command_flank_auto
import lastfleetprotocol.components.design.generated.resources.command_flank_cw
import lastfleetprotocol.components.design.generated.resources.command_flank_ccw
import lastfleetprotocol.components.design.generated.resources.command_combat_unengaged
import lastfleetprotocol.components.design.generated.resources.command_combat_engaged
import lastfleetprotocol.components.design.generated.resources.command_identity_format
import lastfleetprotocol.components.design.generated.resources.command_posture_toggle_format
import lastfleetprotocol.components.design.generated.resources.command_doctrine_label
import lastfleetprotocol.components.design.generated.resources.command_doctrine_concentrate
import lastfleetprotocol.components.design.generated.resources.command_doctrine_faithful
import lastfleetprotocol.components.design.generated.resources.command_doctrine_cooldown_format
import lastfleetprotocol.components.design.generated.resources.division_status_title
import lastfleetprotocol.components.design.generated.resources.division_log_title
import lastfleetprotocol.components.design.generated.resources.division_detail_title
import lastfleetprotocol.components.design.generated.resources.division_detail_none
import lastfleetprotocol.components.design.generated.resources.division_reason_mask_hide
import lastfleetprotocol.components.design.generated.resources.division_reason_mask_show
import lastfleetprotocol.components.design.generated.resources.division_reason_hidden
import lastfleetprotocol.components.design.generated.resources.division_goal_label
import lastfleetprotocol.components.design.generated.resources.division_response_label
import lastfleetprotocol.components.design.generated.resources.division_reason_label
import lastfleetprotocol.components.design.generated.resources.division_activity_label
import lastfleetprotocol.components.design.generated.resources.division_enemy_label
import lastfleetprotocol.components.design.generated.resources.division_reassignment_pending
import lastfleetprotocol.components.design.generated.resources.division_entry_format
import lastfleetprotocol.components.design.generated.resources.division_response_full_commit
import lastfleetprotocol.components.design.generated.resources.division_response_regroup
import lastfleetprotocol.components.design.generated.resources.division_response_preserve
import lastfleetprotocol.components.design.generated.resources.division_response_initiative
import lastfleetprotocol.components.design.generated.resources.division_response_none
import lastfleetprotocol.components.design.generated.resources.division_behaviour_advancing
import lastfleetprotocol.components.design.generated.resources.division_behaviour_flanking
import lastfleetprotocol.components.design.generated.resources.division_behaviour_holding
import lastfleetprotocol.components.design.generated.resources.division_behaviour_withdrawing
import lastfleetprotocol.components.design.generated.resources.division_behaviour_eliminated
import lastfleetprotocol.components.design.generated.resources.division_reason_pursuing_goal
import lastfleetprotocol.components.design.generated.resources.division_reason_strength_advantage
import lastfleetprotocol.components.design.generated.resources.division_reason_goal_within_reach
import lastfleetprotocol.components.design.generated.resources.division_reason_cohesion_lost
import lastfleetprotocol.components.design.generated.resources.division_reason_under_heavy_fire
import lastfleetprotocol.components.design.generated.resources.division_reason_strength_below_preservation
import lastfleetprotocol.components.design.generated.resources.division_reason_goal_infeasible
import lastfleetprotocol.components.design.generated.resources.division_reason_local_opportunity
import lastfleetprotocol.components.design.generated.resources.division_reason_goal_complete
import lastfleetprotocol.components.design.generated.resources.division_reason_division_destroyed
import lastfleetprotocol.components.design.generated.resources.megrim_regular
import lastfleetprotocol.components.design.generated.resources.sairacondensed_black
import lastfleetprotocol.components.design.generated.resources.sairacondensed_bold
import lastfleetprotocol.components.design.generated.resources.sairacondensed_light
import lastfleetprotocol.components.design.generated.resources.sairacondensed_medium
import lastfleetprotocol.components.design.generated.resources.sairacondensed_regular
import lastfleetprotocol.components.design.generated.resources.sairacondensed_semibold
import lastfleetprotocol.components.design.generated.resources.sairacondensed_thin
import lastfleetprotocol.components.design.generated.resources.ship_enemy_1
import lastfleetprotocol.components.design.generated.resources.ship_player_1
import lastfleetprotocol.components.design.generated.resources.sprite_alien_ship
import lastfleetprotocol.components.design.generated.resources.sprite_power_up
import lastfleetprotocol.components.design.generated.resources.sprite_shield
import lastfleetprotocol.components.design.generated.resources.sprite_ship
import lastfleetprotocol.components.design.generated.resources.title_splash
import lastfleetprotocol.components.design.generated.resources.turret_simple_1
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.FontResource
import org.jetbrains.compose.resources.StringResource

object LFRes {
    object Drawable {
        val ic_exit: DrawableResource = Res.drawable.ic_exit
        val ic_back: DrawableResource = Res.drawable.ic_back
        val ic_delete: DrawableResource = Res.drawable.ic_delete
        val ic_menu: DrawableResource = Res.drawable.ic_menu
        val ic_music_off: DrawableResource = Res.drawable.ic_music_off
        val ic_music_on: DrawableResource = Res.drawable.ic_music_on
        val ic_sound_effects_off: DrawableResource = Res.drawable.ic_sound_effects_off
        val ic_sound_effects_on: DrawableResource = Res.drawable.ic_sound_effects_on
        val ic_add: DrawableResource = Res.drawable.ic_add_2
        val ic_range_rings: DrawableResource = Res.drawable.ic_range_rings
        val ic_turret_arcs: DrawableResource = Res.drawable.ic_turret_arcs
        val ic_warning: DrawableResource = Res.drawable.ic_warning
        val sprite_ship: DrawableResource = Res.drawable.sprite_ship
        val sprite_alien_ship: DrawableResource = Res.drawable.sprite_alien_ship
        val sprite_power_up: DrawableResource = Res.drawable.sprite_power_up
        val sprite_shield: DrawableResource = Res.drawable.sprite_shield
        val ship_player_1: DrawableResource = Res.drawable.ship_player_1
        val ship_enemy_1: DrawableResource = Res.drawable.ship_enemy_1
        val turret_simple_1: DrawableResource = Res.drawable.turret_simple_1
        val bullet_laser_green_10: DrawableResource = Res.drawable.bullet_laser_green_10
    }

    object String {
        val title_splash: StringResource = Res.string.title_splash
        val button_new_game: StringResource = Res.string.button_new_game
        val button_continue: StringResource = Res.string.button_continue
        val button_settings: StringResource = Res.string.button_settings
        val button_ship_builder: StringResource = Res.string.button_ship_builder
        val desc_toggle_music: StringResource = Res.string.desc_toggle_music
        val desc_toggle_sound_effects: StringResource = Res.string.desc_toggle_sound_effects
        val desc_toggle_range_rings: StringResource = Res.string.desc_toggle_range_rings
        val desc_toggle_turret_arcs: StringResource = Res.string.desc_toggle_turret_arcs

        val game_paused: StringResource = Res.string.game_paused
        val game_victory: StringResource = Res.string.game_victory
        val game_defeat: StringResource = Res.string.game_defeat
        val game_no_decision: StringResource = Res.string.game_no_decision
        val game_draw: StringResource = Res.string.game_draw
        val game_speed_half: StringResource = Res.string.game_speed_half
        val game_speed_normal: StringResource = Res.string.game_speed_normal
        val game_speed_fast: StringResource = Res.string.game_speed_fast
        val button_resume: StringResource = Res.string.button_resume
        val button_restart: StringResource = Res.string.button_restart
        val button_exit: StringResource = Res.string.button_exit
        val button_cancel: StringResource = Res.string.button_cancel
        val button_ok: StringResource = Res.string.button_ok

        val builder_stats: StringResource = Res.string.builder_stats
        val builder_flightworthy: StringResource = Res.string.builder_flightworthy
        val builder_no_keel: StringResource = Res.string.builder_no_keel
        val builder_mass_exceeds_lift: StringResource = Res.string.builder_mass_exceeds_lift
        val builder_lift: StringResource = Res.string.builder_lift
        val builder_design_name: StringResource = Res.string.builder_design_name
        val builder_thrust: StringResource = Res.string.builder_thrust
        val builder_terminal_velocity: StringResource = Res.string.builder_terminal_velocity
        val builder_turn_rate: StringResource = Res.string.builder_turn_rate
        val builder_unlimited: StringResource = Res.string.builder_unlimited
        val builder_mass: StringResource = Res.string.builder_mass
        val builder_forward: StringResource = Res.string.builder_forward
        val builder_lateral: StringResource = Res.string.builder_lateral
        val builder_reverse: StringResource = Res.string.builder_reverse
        val builder_angular: StringResource = Res.string.builder_angular
        val builder_load_design: StringResource = Res.string.builder_load_design
        val builder_load_error_title: StringResource = Res.string.builder_load_error_title
        val builder_load_error_decode_failed: StringResource = Res.string.builder_load_error_decode_failed
        val builder_load_error_duplicate_slot: StringResource = Res.string.builder_load_error_duplicate_slot
        val builder_load_error_invalid_design: StringResource = Res.string.builder_load_error_invalid_design
        val builder_load_error_missing_design: StringResource = Res.string.builder_load_error_missing_design
        val builder_load_error_unsupported_format: StringResource = Res.string.builder_load_error_unsupported_format
        val builder_no_saved_designs: StringResource = Res.string.builder_no_saved_designs
        val builder_hull_pieces: StringResource = Res.string.builder_hull_pieces
        val builder_keels: StringResource = Res.string.builder_keels
        val builder_pick_keel_title: StringResource = Res.string.builder_pick_keel_title
        val builder_pick_keel_description: StringResource = Res.string.builder_pick_keel_description
        val builder_keel_no_options: StringResource = Res.string.builder_keel_no_options
        val builder_keel_class: StringResource = Res.string.builder_keel_class
        val builder_keel_lift: StringResource = Res.string.builder_keel_lift
        val builder_systems: StringResource = Res.string.builder_systems
        val builder_turrets: StringResource = Res.string.builder_turrets
        val builder_create_hull: StringResource = Res.string.builder_create_hull
        val builder_create_keel: StringResource = Res.string.builder_create_keel
        val builder_create_module: StringResource = Res.string.builder_create_module
        val builder_create_turret: StringResource = Res.string.builder_create_turret
        val builder_ship_class: StringResource = Res.string.builder_ship_class
        val builder_finish: StringResource = Res.string.builder_finish
        val builder_cancel_creation: StringResource = Res.string.builder_cancel_creation
        val builder_item_name: StringResource = Res.string.builder_item_name
        val builder_area: StringResource = Res.string.builder_area
        val builder_armour_hardness: StringResource = Res.string.builder_armour_hardness
        val builder_armour_density: StringResource = Res.string.builder_armour_density
        val builder_drag_forward: StringResource = Res.string.builder_drag_forward
        val builder_drag_lateral: StringResource = Res.string.builder_drag_lateral
        val builder_drag_reverse: StringResource = Res.string.builder_drag_reverse
        val builder_size_category: StringResource = Res.string.builder_size_category
        val builder_module_type: StringResource = Res.string.builder_module_type
        val builder_max_hp: StringResource = Res.string.builder_max_hp
        val builder_density: StringResource = Res.string.builder_density
        val builder_forward_thrust: StringResource = Res.string.builder_forward_thrust
        val builder_lateral_thrust: StringResource = Res.string.builder_lateral_thrust
        val builder_reverse_thrust: StringResource = Res.string.builder_reverse_thrust
        val builder_angular_thrust: StringResource = Res.string.builder_angular_thrust
        val builder_fixed: StringResource = Res.string.builder_fixed
        val builder_rotating: StringResource = Res.string.builder_rotating
        val builder_default_facing: StringResource = Res.string.builder_default_facing
        val builder_limited_rotation: StringResource = Res.string.builder_limited_rotation
        val builder_min_angle: StringResource = Res.string.builder_min_angle
        val builder_max_angle: StringResource = Res.string.builder_max_angle
        val builder_item_attributes: StringResource = Res.string.builder_item_attributes
        val builder_custom_items: StringResource = Res.string.builder_custom_items
        val builder_module_reactor: StringResource = Res.string.builder_module_reactor
        val builder_module_main_engine: StringResource = Res.string.builder_module_main_engine
        val builder_module_bridge: StringResource = Res.string.builder_module_bridge
        val builder_size_small: StringResource = Res.string.builder_size_small
        val builder_size_medium: StringResource = Res.string.builder_size_medium
        val builder_size_large: StringResource = Res.string.builder_size_large
        val builder_duplicate: StringResource = Res.string.builder_duplicate
        val builder_delete: StringResource = Res.string.builder_edit
        val builder_edit: StringResource = Res.string.builder_edit

        // Asset export (Item A)
        val builder_export_item: StringResource = Res.string.builder_export_item
        val builder_export_design: StringResource = Res.string.builder_export_design
        val export_toast_new: StringResource = Res.string.export_toast_new
        val export_toast_overwrite: StringResource = Res.string.export_toast_overwrite
        val export_toast_clipboard: StringResource = Res.string.export_toast_clipboard
        val export_toast_error: StringResource = Res.string.export_toast_error
        val export_toast_bundle_collision: StringResource = Res.string.export_toast_bundle_collision

        // Scenario builder (Item B)
        val scenario_builder_title: StringResource = Res.string.scenario_builder_title
        val scenario_builder_landing_link: StringResource = Res.string.scenario_builder_landing_link
        val scenario_player_team: StringResource = Res.string.scenario_player_team
        val scenario_enemy_team: StringResource = Res.string.scenario_enemy_team
        val scenario_add_slot: StringResource = Res.string.scenario_add_slot
        val scenario_use_demo_defaults: StringResource = Res.string.scenario_use_demo_defaults
        val scenario_save: StringResource = Res.string.scenario_save
        val scenario_load: StringResource = Res.string.scenario_load
        val scenario_launch: StringResource = Res.string.scenario_launch
        val scenario_launch_disabled_hint: StringResource = Res.string.scenario_launch_disabled_hint
        val scenario_remove_slot: StringResource = Res.string.scenario_remove_slot
        val scenario_x_position: StringResource = Res.string.scenario_x_position
        val scenario_y_position: StringResource = Res.string.scenario_y_position
        val scenario_ai_toggle: StringResource = Res.string.scenario_ai_toggle
        val scenario_broken_slot_banner: StringResource = Res.string.scenario_broken_slot_banner
        val scenario_load_dialog_title: StringResource = Res.string.scenario_load_dialog_title
        val scenario_no_saved_scenarios: StringResource = Res.string.scenario_no_saved_scenarios
        val scenario_overwrite_confirm_title: StringResource = Res.string.scenario_overwrite_confirm_title
        val scenario_overwrite_confirm_message: StringResource = Res.string.scenario_overwrite_confirm_message
        val scenario_minimap_empty: StringResource = Res.string.scenario_minimap_empty
        val scenario_name_label: StringResource = Res.string.scenario_name_label
        val test_scenarios_landing_link: StringResource = Res.string.test_scenarios_landing_link
        val scenario_launcher_title: StringResource = Res.string.scenario_launcher_title
        val scenario_launcher_player_admiral: StringResource = Res.string.scenario_launcher_player_admiral
        val scenario_launcher_enemy_admiral: StringResource = Res.string.scenario_launcher_enemy_admiral
        val scenario_launcher_launch: StringResource = Res.string.scenario_launcher_launch
        val scenario_launcher_back: StringResource = Res.string.scenario_launcher_back
        val admiral_auto: StringResource = Res.string.admiral_auto
        val admiral_passive: StringResource = Res.string.admiral_passive
        val admiral_random: StringResource = Res.string.admiral_random
        val admiral_scripted: StringResource = Res.string.admiral_scripted
        val scenario_launcher_player_doctrine: StringResource = Res.string.scenario_launcher_player_doctrine
        val scenario_launcher_enemy_doctrine: StringResource = Res.string.scenario_launcher_enemy_doctrine
        val scenario_launcher_intervention: StringResource = Res.string.scenario_launcher_intervention
        val doctrine_none: StringResource = Res.string.doctrine_none
        val doctrine_assault: StringResource = Res.string.doctrine_assault
        val doctrine_skirmish: StringResource = Res.string.doctrine_skirmish
        val intervention_static: StringResource = Res.string.intervention_static
        val intervention_active: StringResource = Res.string.intervention_active

        // Squadron command bar (fleet-relative command model)
        val command_order_ready: StringResource = Res.string.command_order_ready
        val command_order_assault: StringResource = Res.string.command_order_assault
        val command_order_attack_flank: StringResource = Res.string.command_order_attack_flank
        val command_order_hold: StringResource = Res.string.command_order_hold
        val command_order_withdraw: StringResource = Res.string.command_order_withdraw
        val command_posture_orbit: StringResource = Res.string.command_posture_orbit
        val command_posture_chase: StringResource = Res.string.command_posture_chase
        val command_posture_effective: StringResource = Res.string.command_posture_effective
        val command_posture_close: StringResource = Res.string.command_posture_close
        val command_posture_movement_label: StringResource = Res.string.command_posture_movement_label
        val command_posture_range_label: StringResource = Res.string.command_posture_range_label
        val command_flank_label: StringResource = Res.string.command_flank_label
        val command_flank_auto: StringResource = Res.string.command_flank_auto
        val command_flank_cw: StringResource = Res.string.command_flank_cw
        val command_flank_ccw: StringResource = Res.string.command_flank_ccw
        val command_combat_unengaged: StringResource = Res.string.command_combat_unengaged
        val command_combat_engaged: StringResource = Res.string.command_combat_engaged
        val command_identity_format: StringResource = Res.string.command_identity_format
        val command_posture_toggle_format: StringResource = Res.string.command_posture_toggle_format
        val command_doctrine_label: StringResource = Res.string.command_doctrine_label
        val command_doctrine_concentrate: StringResource = Res.string.command_doctrine_concentrate
        val command_doctrine_faithful: StringResource = Res.string.command_doctrine_faithful
        val command_doctrine_cooldown_format: StringResource = Res.string.command_doctrine_cooldown_format
        val division_status_title: StringResource = Res.string.division_status_title
        val division_log_title: StringResource = Res.string.division_log_title
        val division_detail_title: StringResource = Res.string.division_detail_title
        val division_detail_none: StringResource = Res.string.division_detail_none
        val division_reason_mask_hide: StringResource = Res.string.division_reason_mask_hide
        val division_reason_mask_show: StringResource = Res.string.division_reason_mask_show
        val division_reason_hidden: StringResource = Res.string.division_reason_hidden
        val division_goal_label: StringResource = Res.string.division_goal_label
        val division_response_label: StringResource = Res.string.division_response_label
        val division_reason_label: StringResource = Res.string.division_reason_label
        val division_activity_label: StringResource = Res.string.division_activity_label
        val division_enemy_label: StringResource = Res.string.division_enemy_label
        val division_reassignment_pending: StringResource = Res.string.division_reassignment_pending
        val division_entry_format: StringResource = Res.string.division_entry_format
        val division_response_full_commit: StringResource = Res.string.division_response_full_commit
        val division_response_regroup: StringResource = Res.string.division_response_regroup
        val division_response_preserve: StringResource = Res.string.division_response_preserve
        val division_response_initiative: StringResource = Res.string.division_response_initiative
        val division_response_none: StringResource = Res.string.division_response_none
        val division_behaviour_advancing: StringResource = Res.string.division_behaviour_advancing
        val division_behaviour_flanking: StringResource = Res.string.division_behaviour_flanking
        val division_behaviour_holding: StringResource = Res.string.division_behaviour_holding
        val division_behaviour_withdrawing: StringResource = Res.string.division_behaviour_withdrawing
        val division_behaviour_eliminated: StringResource = Res.string.division_behaviour_eliminated
        val division_reason_pursuing_goal: StringResource = Res.string.division_reason_pursuing_goal
        val division_reason_strength_advantage: StringResource = Res.string.division_reason_strength_advantage
        val division_reason_goal_within_reach: StringResource = Res.string.division_reason_goal_within_reach
        val division_reason_cohesion_lost: StringResource = Res.string.division_reason_cohesion_lost
        val division_reason_under_heavy_fire: StringResource = Res.string.division_reason_under_heavy_fire
        val division_reason_strength_below_preservation: StringResource = Res.string.division_reason_strength_below_preservation
        val division_reason_goal_infeasible: StringResource = Res.string.division_reason_goal_infeasible
        val division_reason_local_opportunity: StringResource = Res.string.division_reason_local_opportunity
        val division_reason_goal_complete: StringResource = Res.string.division_reason_goal_complete
        val division_reason_division_destroyed: StringResource = Res.string.division_reason_division_destroyed
    }

    object Font {
        val megrim_regular: FontResource = Res.font.megrim_regular
        val sairacondensed_black: FontResource = Res.font.sairacondensed_black
        val sairacondensed_bold: FontResource = Res.font.sairacondensed_bold
        val sairacondensed_light: FontResource = Res.font.sairacondensed_light
        val sairacondensed_medium: FontResource = Res.font.sairacondensed_medium
        val sairacondensed_regular: FontResource = Res.font.sairacondensed_regular
        val sairacondensed_semibold: FontResource = Res.font.sairacondensed_semibold
        val sairacondensed_thin: FontResource = Res.font.sairacondensed_thin
    }
}
