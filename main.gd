extends Node3D
# Team Deathmatch: 4 v 4, third person, touch controls

const HALF_X := 22.0
const HALF_Z := 32.0
const KILL_GOAL := 40
const MATCH_TIME := 300.0
const STICK_RADIUS := 110.0
const MAG := 30
const BLUE := Color(0.2, 0.42, 0.85)
const RED := Color(0.82, 0.22, 0.18)

class Soldier extends CharacterBody3D:
	var team := 0
	var health := 100.0
	var alive := true
	var cooldown := 0.0
	var respawn := 0.0
	var strafe := 1.0
	var strafe_time := 0.0
	var detour := 0.0
	var model: Node3D

var soldiers: Array[Soldier] = []
var player: Soldier
var rig: Node3D
var arm: SpringArm3D
var camera: Camera3D
var yaw := 0.0
var pitch := -0.15
var kills := [0, 0]
var time_left := MATCH_TIME
var ammo := MAG
var reload := 0.0
var over := false

var move_id := -1
var look_id := -1
var fire_id := -1
var move_origin := Vector2.ZERO
var stick := Vector2.ZERO

var info: Label
var status: Label
var center: Label
var base: Panel
var knob: Panel
var fire_button: Panel
var reload_button: Panel
var cross: Array[ColorRect] = []
var shot_sound: AudioStreamWAV

func _ready() -> void:
	_build_world()
	_build_soldiers()
	_build_camera()
	_build_ui()
	shot_sound = _make_shot_sound()

# ---------- world ----------

func _material(color: Color) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = 0.9
	return m

func _mesh_box(size: Vector3, color: Color, pos: Vector3, parent: Node) -> MeshInstance3D:
	var node := MeshInstance3D.new()
	var mesh := BoxMesh.new()
	mesh.size = size
	mesh.material = _material(color)
	node.mesh = mesh
	node.position = pos
	parent.add_child(node)
	return node

func _solid(size: Vector3, color: Color, pos: Vector3) -> void:
	var body := StaticBody3D.new()
	body.position = pos
	var shape := CollisionShape3D.new()
	var box := BoxShape3D.new()
	box.size = size
	shape.shape = box
	body.add_child(shape)
	_mesh_box(size, color, Vector3.ZERO, body)
	add_child(body)

func _build_world() -> void:
	var sky := Sky.new()
	sky.sky_material = ProceduralSkyMaterial.new()
	var env := Environment.new()
	env.background_mode = Environment.BG_SKY
	env.sky = sky
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color(0.65, 0.65, 0.7)
	env.ambient_light_energy = 0.7
	var world := WorldEnvironment.new()
	world.environment = env
	add_child(world)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-50, 35, 0)
	sun.shadow_enabled = true
	add_child(sun)

	_solid(Vector3(HALF_X * 2, 1, HALF_Z * 2), Color(0.55, 0.49, 0.38), Vector3(0, -0.5, 0))
	var wall := Color(0.62, 0.56, 0.47)
	for side in [-1.0, 1.0]:
		_solid(Vector3(1, 5, HALF_Z * 2), wall, Vector3(side * HALF_X, 2.5, 0))
		_solid(Vector3(HALF_X * 2, 5, 1), wall, Vector3(0, 2.5, side * HALF_Z))

	var crate := Color(0.55, 0.36, 0.17)
	var container := [Color(0.2, 0.45, 0.5), Color(0.6, 0.3, 0.2)]
	# mirrored cover so both teams are equal
	for m in [-1.0, 1.0]:
		_solid(Vector3(6, 2.6, 2.4), container[0], Vector3(-11 * m, 1.3, 12 * m))
		_solid(Vector3(2.4, 2.6, 7), container[1], Vector3(13 * m, 1.3, 7 * m))
		_solid(Vector3(8, 3, 0.8), wall, Vector3(3 * m, 1.5, 19 * m))
		_solid(Vector3(1.6, 1.3, 1.6), crate, Vector3(5 * m, 0.65, 9 * m))
		_solid(Vector3(1.6, 1.3, 1.6), crate, Vector3(6.7 * m, 0.65, 9 * m))
		_solid(Vector3(1.6, 1.3, 1.6), crate, Vector3(-16 * m, 0.65, 2 * m))
		_solid(Vector3(4, 1.3, 0.8), wall, Vector3(-5 * m, 0.65, 4 * m))
	_solid(Vector3(3, 3.2, 3), wall, Vector3(0, 1.6, 0))

# ---------- soldiers ----------

func _spawn_point(team: int) -> Vector3:
	var z := HALF_Z - 4.0
	if team == 1:
		z = -z
	return Vector3(randf_range(-14.0, 14.0), 0.05, z)

func _make_soldier(team: int) -> Soldier:
	var s := Soldier.new()
	s.team = team
	var shape := CollisionShape3D.new()
	var capsule := CapsuleShape3D.new()
	capsule.radius = 0.4
	capsule.height = 1.8
	shape.shape = capsule
	shape.position.y = 0.9
	s.add_child(shape)

	s.model = Node3D.new()
	s.add_child(s.model)
	var uniform: Color = BLUE if team == 0 else RED
	var skin := Color(0.9, 0.72, 0.56)
	var dark := Color(0.13, 0.13, 0.14)
	_mesh_box(Vector3(0.62, 0.7, 0.36), uniform, Vector3(0, 1.15, 0), s.model)
	_mesh_box(Vector3(0.5, 0.55, 0.2), uniform.darkened(0.5), Vector3(0, 1.17, 0.27), s.model)
	_mesh_box(Vector3(0.34, 0.34, 0.34), skin, Vector3(0, 1.69, 0), s.model)
	_mesh_box(Vector3(0.42, 0.18, 0.42), uniform.darkened(0.3), Vector3(0, 1.9, 0), s.model)
	for x in [-0.17, 0.17]:
		_mesh_box(Vector3(0.24, 0.8, 0.28), dark.lightened(0.15), Vector3(x, 0.4, 0), s.model)
	for x in [-0.4, 0.4]:
		_mesh_box(Vector3(0.16, 0.16, 0.55), uniform, Vector3(x * 0.8, 1.28, -0.25), s.model)
	_mesh_box(Vector3(0.1, 0.16, 1.0), dark, Vector3(0.18, 1.25, -0.6), s.model)
	add_child(s)
	s.position = _spawn_point(team)
	s.rotation.y = 0.0 if team == 0 else PI
	soldiers.append(s)
	return s

func _build_soldiers() -> void:
	for team in 2:
		for i in 4:
			var s := _make_soldier(team)
			if team == 0 and i == 0:
				player = s

func _build_camera() -> void:
	rig = Node3D.new()
	add_child(rig)
	arm = SpringArm3D.new()
	arm.spring_length = 3.6
	arm.margin = 0.2
	arm.add_excluded_object(player.get_rid())
	rig.add_child(arm)
	camera = Camera3D.new()
	camera.fov = 70
	arm.add_child(camera)
	_update_camera()

func _update_camera() -> void:
	var right := Vector3.RIGHT.rotated(Vector3.UP, yaw)
	rig.position = player.position + Vector3(0, 1.9, 0) + right * 0.7
	rig.rotation = Vector3(pitch, yaw, 0)

# ---------- interface ----------

func _circle(diameter: float, color: Color, parent: Node) -> Panel:
	var p := Panel.new()
	var style := StyleBoxFlat.new()
	style.bg_color = color
	style.set_corner_radius_all(int(diameter / 2))
	p.add_theme_stylebox_override("panel", style)
	p.size = Vector2(diameter, diameter)
	p.mouse_filter = Control.MOUSE_FILTER_IGNORE
	parent.add_child(p)
	return p

func _text(parent: Node, size: int) -> Label:
	var l := Label.new()
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_outline_color", Color.BLACK)
	l.add_theme_constant_override("outline_size", 8)
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	parent.add_child(l)
	return l

func _button_text(button: Panel, value: String) -> void:
	var l := _text(button, 30)
	l.text = value
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	l.size = button.size

func _build_ui() -> void:
	var layer := CanvasLayer.new()
	add_child(layer)
	info = _text(layer, 34)
	status = _text(layer, 34)
	center = _text(layer, 54)
	center.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	for i in 2:
		var r := ColorRect.new()
		r.color = Color.WHITE
		r.size = Vector2(26, 3) if i == 0 else Vector2(3, 26)
		r.mouse_filter = Control.MOUSE_FILTER_IGNORE
		layer.add_child(r)
		cross.append(r)
	base = _circle(STICK_RADIUS * 2, Color(1, 1, 1, 0.2), layer)
	knob = _circle(90, Color(1, 1, 1, 0.6), layer)
	base.visible = false
	knob.visible = false
	fire_button = _circle(170, Color(0.9, 0.2, 0.15, 0.6), layer)
	_button_text(fire_button, "شلیک")
	reload_button = _circle(100, Color(0, 0, 0, 0.45), layer)
	_button_text(reload_button, "خشاب")
	get_viewport().size_changed.connect(_layout)
	_layout()

func _layout() -> void:
	var view := get_viewport().get_visible_rect().size
	info.position = Vector2(view.x / 2 - 220, 15)
	status.position = Vector2(30, view.y - 70)
	center.position = Vector2(0, view.y * 0.25)
	center.size = Vector2(view.x, 200)
	for r in cross:
		r.position = view / 2 - r.size / 2
	fire_button.position = view - Vector2(280, 270)
	reload_button.position = view - Vector2(400, 130)

func _inside(button: Panel, point: Vector2) -> bool:
	return point.distance_to(button.position + button.size / 2) <= button.size.x / 2 + 10

func _input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		if event.pressed:
			if over:
				if time_left < -2.0:
					get_tree().reload_current_scene()
			elif _inside(fire_button, event.position):
				fire_id = event.index
			elif _inside(reload_button, event.position):
				_start_reload()
			elif event.position.x < get_viewport().get_visible_rect().size.x * 0.45:
				move_id = event.index
				move_origin = event.position
				base.position = move_origin - base.size / 2
				knob.position = move_origin - knob.size / 2
				base.visible = true
				knob.visible = true
			else:
				look_id = event.index
		else:
			if event.index == move_id:
				move_id = -1
				stick = Vector2.ZERO
				base.visible = false
				knob.visible = false
			if event.index == look_id:
				look_id = -1
			if event.index == fire_id:
				fire_id = -1
	elif event is InputEventScreenDrag:
		if event.index == move_id:
			var offset: Vector2 = (event.position - move_origin).limit_length(STICK_RADIUS)
			stick = offset / STICK_RADIUS
			knob.position = move_origin + offset - knob.size / 2
		elif event.index == look_id or event.index == fire_id:
			yaw -= event.relative.x * 0.005
			pitch = clampf(pitch - event.relative.y * 0.004, -0.8, 0.5)

# ---------- combat ----------

func _ray(from: Vector3, to: Vector3, ignore: Soldier) -> Dictionary:
	var query := PhysicsRayQueryParameters3D.create(from, to)
	query.exclude = [ignore.get_rid()]
	return get_world_3d().direct_space_state.intersect_ray(query)

func _make_shot_sound() -> AudioStreamWAV:
	var data := PackedByteArray()
	for i in 2200:
		var fade := pow(1.0 - i / 2200.0, 3.0)
		data.append(int(randf_range(-110.0, 110.0) * fade) & 0xff)
	var wav := AudioStreamWAV.new()
	wav.format = AudioStreamWAV.FORMAT_8_BITS
	wav.mix_rate = 11025
	wav.data = data
	return wav

func _play_shot(at: Vector3) -> void:
	var sound := AudioStreamPlayer3D.new()
	sound.stream = shot_sound
	sound.unit_size = 8.0
	add_child(sound)
	sound.position = at
	sound.finished.connect(sound.queue_free)
	sound.play()

func _tracer(from: Vector3, to: Vector3) -> void:
	var length := from.distance_to(to)
	if length < 0.5:
		return
	var line := _mesh_box(Vector3(0.04, 0.04, length), Color(1, 0.9, 0.3), (from + to) / 2, self)
	var direction := (to - from).normalized()
	var up := Vector3.UP if absf(direction.y) < 0.99 else Vector3.RIGHT
	line.look_at(to, up)
	get_tree().create_timer(0.05).timeout.connect(line.queue_free)

func _muzzle(s: Soldier) -> Vector3:
	return s.model.global_transform * Vector3(0.18, 1.25, -1.15)

func _damage(victim: Soldier, amount: float, attacker: Soldier) -> void:
	if not victim.alive or victim.team == attacker.team or over:
		return
	victim.health -= amount
	if victim.health <= 0.0:
		victim.alive = false
		victim.respawn = 3.0
		victim.visible = false
		victim.collision_layer = 0
		victim.collision_mask = 0
		kills[attacker.team] += 1
		if kills[attacker.team] >= KILL_GOAL:
			_finish()

func _revive(s: Soldier) -> void:
	s.alive = true
	s.health = 100.0
	s.visible = true
	s.collision_layer = 1
	s.collision_mask = 1
	s.position = _spawn_point(s.team)
	if s == player:
		ammo = MAG
		reload = 0.0
		yaw = 0.0

func _start_reload() -> void:
	if reload <= 0.0 and ammo < MAG:
		reload = 1.6

func _player_shoot() -> void:
	player.cooldown = 0.11
	ammo -= 1
	var direction := -camera.global_transform.basis.z
	direction += Vector3(randf_range(-0.012, 0.012), randf_range(-0.012, 0.012), randf_range(-0.012, 0.012))
	direction = direction.normalized()
	var start := camera.global_position + direction * arm.get_hit_length()
	var end := start + direction * 100.0
	var hit := _ray(start, end, player)
	if not hit.is_empty():
		end = hit.position
		if hit.collider is Soldier:
			_damage(hit.collider, 22.0, player)
	_tracer(_muzzle(player), end)
	_play_shot(_muzzle(player))
	if ammo <= 0:
		_start_reload()

func _bot(s: Soldier, delta: float) -> void:
	var target: Soldier = null
	var best := 1000.0
	var sees := false
	var eye := s.position + Vector3(0, 1.5, 0)
	for other in soldiers:
		if other.team == s.team or not other.alive:
			continue
		var distance := s.position.distance_to(other.position)
		var hit := _ray(eye, other.position + Vector3(0, 1.2, 0), s)
		var visible_now: bool = not hit.is_empty() and hit.collider == other and distance < 30.0
		# visible enemies come first
		var rank := distance if visible_now else distance + 100.0
		if rank < best:
			best = rank
			target = other
			sees = visible_now
	var direction := Vector3.ZERO
	if target:
		var to := target.position - s.position
		to.y = 0
		var forward := to.normalized()
		s.rotation.y = atan2(-forward.x, -forward.z)
		s.strafe_time -= delta
		if s.strafe_time <= 0.0:
			s.strafe_time = randf_range(0.6, 1.6)
			s.strafe = -1.0 if randf() < 0.5 else 1.0
		var side := Vector3(-forward.z, 0, forward.x) * s.strafe
		if sees:
			direction = side * 0.7
			if to.length() > 14.0:
				direction += forward * 0.6
			if s.cooldown <= 0.0:
				s.cooldown = randf_range(0.35, 0.8)
				var aim := target.position + Vector3(0, 1.2, 0)
				var chance := clampf(0.75 - to.length() * 0.018, 0.15, 0.65)
				if randf() < chance:
					_damage(target, 14.0, s)
				else:
					aim += Vector3(randf_range(-1, 1), randf_range(-0.5, 0.8), randf_range(-1, 1))
				_tracer(_muzzle(s), aim)
				_play_shot(_muzzle(s))
		else:
			direction = forward
			if s.detour > 0.0:
				s.detour -= delta
				direction = (side + forward * 0.25).normalized()
	_move(s, direction, 3.8)
	if not sees and direction != Vector3.ZERO and s.detour <= 0.0:
		var real := s.get_real_velocity()
		if Vector2(real.x, real.z).length() < 1.5:
			s.detour = randf_range(0.8, 1.6)
			s.strafe_time = s.detour

func _move(s: Soldier, direction: Vector3, speed: float) -> void:
	s.velocity.x = direction.x * speed
	s.velocity.z = direction.z * speed
	s.velocity.y = 0.0 if s.is_on_floor() else s.velocity.y - 0.4
	s.move_and_slide()

func _finish() -> void:
	over = true
	time_left = 0.0
	fire_id = -1
	var result := "مساوی!"
	if kills[0] > kills[1]:
		result = "تیم تو برد!"
	elif kills[1] > kills[0]:
		result = "تیم قرمز برد!"
	center.text = result + "\nبرای بازی دوباره لمس کن"

func _physics_process(delta: float) -> void:
	if over:
		time_left -= delta
		return
	time_left -= delta
	if time_left <= 0.0:
		_finish()
		return
	for s in soldiers:
		s.cooldown -= delta
		if not s.alive:
			s.respawn -= delta
			if s.respawn <= 0.0:
				_revive(s)
		elif s != player:
			_bot(s, delta)
	if player.alive:
		player.rotation.y = yaw
		var direction := Vector3(stick.x, 0, stick.y).rotated(Vector3.UP, yaw)
		_move(player, direction, 5.5)
		if reload > 0.0:
			reload -= delta
			if reload <= 0.0:
				ammo = MAG
		elif fire_id != -1 and player.cooldown <= 0.0 and ammo > 0:
			_player_shoot()
	_update_camera()
	info.text = "آبی %d  -  %d قرمز     %d:%02d" % [kills[0], kills[1], int(time_left) / 60, int(time_left) % 60]
	var ammo_text := "..." if reload > 0.0 else str(ammo)
	status.text = "جان: %d    تیر: %s" % [maxi(0, ceili(player.health)), ammo_text]
	if not over:
		center.text = "" if player.alive else "کشته شدی! %d" % ceili(player.respawn)
