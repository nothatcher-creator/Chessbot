-- Tiles: a small block-building mod for GTA San Andreas (MoonLoader).
--
-- Look at a surface, press a key, and a block snaps onto a 3D grid.
-- Look at a block face and the next block goes on that face, so you can
-- stack walls, towers and ramps the way you would in a voxel game.
--
-- The "blocks" are ordinary SA world objects (crates, hay bales, ...).
-- Each block type uses its own model's bounding box as its grid cell,
-- so blocks of the same type tile with no gaps.

script_name("Tiles")
script_author("tiles-mod")
script_version("1.0")
script_description("Place and remove grid-snapped blocks, voxel style")

local vkeys = require "vkeys"

---------------------------------------------------------------------------
-- Settings (edit these)
---------------------------------------------------------------------------

local KEY_TOGGLE   = vkeys.VK_B         -- build mode on / off
local KEY_PLACE    = vkeys.VK_N         -- place a block
local KEY_REMOVE   = vkeys.VK_M         -- remove the block you look at
local KEY_PREV     = vkeys.VK_OEM_4     -- [  previous block type
local KEY_NEXT     = vkeys.VK_OEM_6     -- ]  next block type
local KEY_CLEARALL = vkeys.VK_DELETE    -- press twice to delete every block

local REACH        = 40.0   -- how far you can build, in metres
local MAX_BLOCKS   = 250    -- SA's object pool is small; stay well under it

-- Block palette: any SA object model id works. Box-shaped models look best.
-- Models that fail to load are skipped with a message.
local PALETTE = {
  { id = 1271, name = "Wooden crate" },
  { id = 3800, name = "Small crate" },
  { id = 3798, name = "Big crate" },
  { id = 1685, name = "Brick pallet" },
  { id = 3374, name = "Hay bale" },
  { id = 2935, name = "Shipping container" },
}

local SAVE_FILE = getWorkingDirectory() .. "\\config\\tiles_world.txt"

---------------------------------------------------------------------------
-- State
---------------------------------------------------------------------------

local buildMode   = false
local selected    = 1
local blocks      = {}   -- key -> { obj, model, ix, iy, iz, interior }
local byHandle    = {}   -- object handle -> key
local blockCount  = 0
local origin      = nil  -- grid origin {x, y, z}; set by the first block
local dims        = {}   -- model id -> { sx, sy, sz, cx, cy, cz }
local clearArmed  = 0    -- time the clear-all key was first pressed
local font        = nil

---------------------------------------------------------------------------
-- Helpers
---------------------------------------------------------------------------

local function note(text)
  printStringNow(text, 1500)
end

local function loadModel(id)
  if not isModelAvailable(id) then return false end
  if not hasModelLoaded(id) then
    requestModel(id)
    loadAllModelsNow()
  end
  return hasModelLoaded(id)
end

-- Cell size and bounding box centre of a model, cached.
local function modelDims(id)
  if dims[id] then return dims[id] end
  if not loadModel(id) then return nil end
  local x1, y1, z1, x2, y2, z2 = getModelDimensions(id)
  local d = {
    sx = math.max(x2 - x1, 0.1),
    sy = math.max(y2 - y1, 0.1),
    sz = math.max(z2 - z1, 0.1),
    cx = (x1 + x2) / 2,
    cy = (y1 + y2) / 2,
    cz = (z1 + z2) / 2,
  }
  dims[id] = d
  return d
end

local function cellKey(model, ix, iy, iz)
  return string.format("%d:%d,%d,%d", model, ix, iy, iz)
end

-- World point -> cell index for a model's grid.
local function toCell(d, x, y, z)
  return math.floor((x - origin[1]) / d.sx),
         math.floor((y - origin[2]) / d.sy),
         math.floor((z - origin[3]) / d.sz)
end

-- Cell index -> world-space min corner of the cell.
local function cellMin(d, ix, iy, iz, o)
  o = o or origin
  return o[1] + ix * d.sx,
         o[2] + iy * d.sy,
         o[3] + iz * d.sz
end

local function cameraRay()
  local cx, cy, cz = getActiveCameraCoordinates()
  local px, py, pz = getActiveCameraPointAt()
  local dx, dy, dz = px - cx, py - cy, pz - cz
  local len = math.sqrt(dx * dx + dy * dy + dz * dz)
  if len < 0.0001 then return nil end
  dx, dy, dz = dx / len, dy / len, dz / len
  local ok, col = processLineOfSight(cx, cy, cz,
    cx + dx * REACH, cy + dy * REACH, cz + dz * REACH,
    true, true, false, true, false, false, false, false)
  return ok, col, cx, cy, cz, dx, dy, dz
end

---------------------------------------------------------------------------
-- Block management
---------------------------------------------------------------------------

local function spawnBlock(model, ix, iy, iz, interior)
  local key = cellKey(model, ix, iy, iz)
  if blocks[key] then return false, "Something is already there" end
  if blockCount >= MAX_BLOCKS then return false, "Block limit reached" end
  local d = modelDims(model)
  if not d then return false, "Model " .. model .. " did not load" end

  local mx, my, mz = cellMin(d, ix, iy, iz)
  -- Put the model's bounding box centre on the cell centre.
  local x = mx + d.sx / 2 - d.cx
  local y = my + d.sy / 2 - d.cy
  local z = mz + d.sz / 2 - d.cz

  local obj = createObject(model, x, y, z)
  setObjectHeading(obj, 0.0)
  setObjectCoordinates(obj, x, y, z)
  freezeObjectPosition(obj, true)
  setObjectCollision(obj, true)
  if interior and interior ~= 0 then linkObjectToInterior(obj, interior) end

  blocks[key] = { obj = obj, model = model, ix = ix, iy = iy, iz = iz,
                  interior = interior or 0 }
  byHandle[obj] = key
  blockCount = blockCount + 1
  return true
end

local function despawnBlock(key)
  local b = blocks[key]
  if not b then return end
  if doesObjectExist(b.obj) then deleteObject(b.obj) end
  byHandle[b.obj] = nil
  blocks[key] = nil
  blockCount = blockCount - 1
end

local function saveWorld()
  local f = io.open(SAVE_FILE, "w")
  if not f then return end
  if origin then
    f:write(string.format("origin %.4f %.4f %.4f\n", origin[1], origin[2], origin[3]))
  end
  for _, b in pairs(blocks) do
    f:write(string.format("block %d %d %d %d %d\n", b.model, b.ix, b.iy, b.iz, b.interior))
  end
  f:close()
end

local function loadWorld()
  local f = io.open(SAVE_FILE, "r")
  if not f then return end
  for line in f:lines() do
    local ox, oy, oz = line:match("^origin (%S+) (%S+) (%S+)")
    if ox then
      origin = { tonumber(ox), tonumber(oy), tonumber(oz) }
    else
      local m, ix, iy, iz, int = line:match("^block (%-?%d+) (%-?%d+) (%-?%d+) (%-?%d+) ?(%-?%d*)")
      if m and origin then
        spawnBlock(tonumber(m), tonumber(ix), tonumber(iy), tonumber(iz), tonumber(int) or 0)
      end
    end
  end
  f:close()
end

local function clearAll()
  for key in pairs(blocks) do despawnBlock(key) end
  origin = nil
  saveWorld()
end

---------------------------------------------------------------------------
-- Targeting
---------------------------------------------------------------------------

-- Where would a block of `model` go right now? Returns ix, iy, iz or nil.
-- Before the first block exists it returns 0, 0, 0 plus the grid origin
-- that placing it would create.
local function placementTarget(model)
  local d = modelDims(model)
  if not d then return nil end
  local ok, col, cx, cy, cz, dx, dy, dz = cameraRay()
  if ok == nil then return nil end

  local hx, hy, hz, nx, ny, nz
  if ok and col then
    hx, hy, hz = col.pos[1], col.pos[2], col.pos[3]
    nx, ny, nz = col.normal[1], col.normal[2], col.normal[3]
  else
    -- Nothing hit: build in mid-air a few metres ahead.
    local dist = math.max(d.sx, d.sy, d.sz) * 2 + 3
    hx, hy, hz = cx + dx * dist, cy + dy * dist, cz + dz * dist
    nx, ny, nz = 0, 0, 0
  end

  if not origin then
    -- First block: anchor the grid so it sits flush on what you aimed at.
    return 0, 0, 0, { hx - d.sx / 2, hy - d.sy / 2, hz }
  end

  -- Step a little off the surface along its normal, into the free cell.
  local eps = 0.05
  return toCell(d, hx + nx * eps, hy + ny * eps, hz + nz * eps)
end

-- The block under the crosshair, if it is one of ours.
local function targetedBlock()
  local ok, col = cameraRay()
  if not ok or not col or col.entityType ~= 4 or col.entity == 0 then return nil end
  local handle = getObjectPointerHandle(col.entity)
  return byHandle[handle]
end

---------------------------------------------------------------------------
-- Drawing
---------------------------------------------------------------------------

local function drawBox(x1, y1, z1, x2, y2, z2, color)
  local c = {
    { x1, y1, z1 }, { x2, y1, z1 }, { x2, y2, z1 }, { x1, y2, z1 },
    { x1, y1, z2 }, { x2, y1, z2 }, { x2, y2, z2 }, { x1, y2, z2 },
  }
  local s = {}
  for i = 1, 8 do
    if not isPointOnScreen(c[i][1], c[i][2], c[i][3], 0.0) then return end
    local sx, sy = convert3DCoordsToScreen(c[i][1], c[i][2], c[i][3])
    s[i] = { sx, sy }
  end
  local edges = { {1,2},{2,3},{3,4},{4,1}, {5,6},{6,7},{7,8},{8,5},
                  {1,5},{2,6},{3,7},{4,8} }
  for _, e in ipairs(edges) do
    local a, b = s[e[1]], s[e[2]]
    renderDrawLine(a[1], a[2], b[1], b[2], 2.0, color)
  end
end

local function drawHud()
  local sw, sh = getScreenResolution()
  local p = PALETTE[selected]
  local lines = {
    "BUILD MODE",
    string.format("Block: %s (%d)  [%d/%d]", p.name, p.id, selected, #PALETTE),
    string.format("Placed: %d / %d", blockCount, MAX_BLOCKS),
    "N place   M remove   [ ] change block   B exit   Del x2 clear",
  }
  local y = sh * 0.70
  for i, text in ipairs(lines) do
    local color = (i == 1) and 0xFFFFD34D or 0xFFFFFFFF
    renderFontDrawText(font, text, sw * 0.02, y, color)
    y = y + renderGetFontDrawHeight(font) + 2
  end
  -- Crosshair dot.
  renderDrawBox(sw / 2 - 2, sh / 2 - 2, 4, 4, 0xFFFFFFFF)
end

---------------------------------------------------------------------------
-- Main loop
---------------------------------------------------------------------------

local function pickNext(step)
  for _ = 1, #PALETTE do
    selected = (selected - 1 + step) % #PALETTE + 1
    if modelDims(PALETTE[selected].id) then return end
    note("~r~Skipping model " .. PALETTE[selected].id)
  end
end

function main()
  while not isPlayerPlaying(PLAYER_HANDLE) do wait(100) end
  font = renderCreateFont("Arial", 10, 5)
  createDirectory(getWorkingDirectory() .. "\\config")
  loadWorld()
  if blockCount > 0 then note("~g~Tiles: loaded " .. blockCount .. " blocks") end

  while true do
    wait(0)
    if not isGamePaused() then
      if isKeyJustPressed(KEY_TOGGLE) then
        buildMode = not buildMode
        note(buildMode and "~g~Build mode on" or "~r~Build mode off")
      end

      if buildMode then
        local model = PALETTE[selected].id
        local ix, iy, iz, anchor = placementTarget(model)
        local d = modelDims(model)

        if d and ix then
          local x1, y1, z1 = cellMin(d, ix, iy, iz, anchor)
          drawBox(x1, y1, z1, x1 + d.sx, y1 + d.sy, z1 + d.sz, 0xFF4DFF88)
        end
        local hover = targetedBlock()
        if hover then
          local b = blocks[hover]
          local bd = modelDims(b.model)
          local x1, y1, z1 = cellMin(bd, b.ix, b.iy, b.iz)
          drawBox(x1, y1, z1, x1 + bd.sx, y1 + bd.sy, z1 + bd.sz, 0xFFFF5555)
        end
        drawHud()

        if isKeyJustPressed(KEY_PLACE) and d then
          if not origin and anchor then origin = anchor end
          if ix then
            local ok, why = spawnBlock(model, ix, iy, iz, getActiveInterior())
            if ok then
              addOneOffSound(0.0, 0.0, 0.0, 1052)
              saveWorld()
            else
              note("~r~" .. why)
            end
          end
        end

        if isKeyJustPressed(KEY_REMOVE) then
          if hover then
            despawnBlock(hover)
            if blockCount == 0 then origin = nil end
            addOneOffSound(0.0, 0.0, 0.0, 1053)
            saveWorld()
          end
        end

        if isKeyJustPressed(KEY_NEXT) then pickNext(1) end
        if isKeyJustPressed(KEY_PREV) then pickNext(-1) end

        if isKeyJustPressed(KEY_CLEARALL) then
          if os.clock() - clearArmed < 2.0 then
            clearAll()
            clearArmed = 0
            note("~r~All blocks removed")
          else
            clearArmed = os.clock()
            note("Press Delete again to remove every block")
          end
        end
      end
    end
  end
end

function onScriptTerminate(script, quitGame)
  if script == thisScript() then
    saveWorld()
    for _, b in pairs(blocks) do
      if doesObjectExist(b.obj) then deleteObject(b.obj) end
    end
  end
end
