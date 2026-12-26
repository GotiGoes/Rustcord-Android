//! Read-only decoder for the server folders in Discord's `settings-proto/1`
//! (field 14), reduced from desktop RustCord's `settings_proto.rs`.

pub struct Folder {
    pub id: u64,
    pub name: String,
    pub color: Option<u32>,
    pub guild_ids: Vec<u64>,
}

fn varint(b: &[u8], at: &mut usize) -> Option<u64> {
    let mut out = 0u64;
    for shift in (0..64).step_by(7) {
        let byte = *b.get(*at)?;
        *at += 1;
        out |= u64::from(byte & 0x7f) << shift;
        if byte < 0x80 {
            return Some(out);
        }
    }
    None
}

/// (field number, varint value, length-delimited or fixed payload)
fn fields(b: &[u8]) -> Option<Vec<(u64, u64, &[u8])>> {
    let (mut at, mut out) = (0, Vec::new());
    while at < b.len() {
        let key = varint(b, &mut at)?;
        let (mut value, mut data): (u64, &[u8]) = (0, &[]);
        let len = match key & 7 {
            0 => {
                value = varint(b, &mut at)?;
                0
            }
            1 => 8,
            2 => usize::try_from(varint(b, &mut at)?).ok()?,
            5 => 4,
            _ => return None,
        };
        if len > 0 {
            data = b.get(at..at.checked_add(len)?)?;
            at += len;
        }
        out.push((key >> 3, value, data));
    }
    Some(out)
}

fn wrapped(b: &[u8]) -> Option<u64> {
    Some(fields(b)?.iter().find(|f| f.0 == 1).map_or(0, |f| f.1))
}

/// Real folders only; standalone servers have no folder id.
pub fn decode(settings: &[u8]) -> Option<Vec<Folder>> {
    let mut out = Vec::new();
    for section in fields(settings)?.into_iter().filter(|f| f.0 == 14) {
        for entry in fields(section.2)?.into_iter().filter(|f| f.0 == 1) {
            let mut folder = Folder { id: 0, name: String::new(), color: None, guild_ids: Vec::new() };
            for (number, _, data) in fields(entry.2)? {
                match number {
                    1 => folder.guild_ids.extend(data.chunks_exact(8).filter_map(|c| c.try_into().ok()).map(u64::from_le_bytes)),
                    2 => folder.id = wrapped(data)?,
                    3 => {
                        if let Some(name) = fields(data)?.iter().find(|f| f.0 == 1) {
                            folder.name = String::from_utf8_lossy(name.2).into_owned();
                        }
                    }
                    4 => folder.color = u32::try_from(wrapped(data)?).ok().filter(|c| *c <= 0xff_ffff),
                    _ => {}
                }
            }
            if folder.id != 0 || !folder.guild_ids.is_empty() {
                out.push(folder);
            }
        }
    }
    Some(out)
}

fn child(b: &[u8], number: u64) -> Option<&[u8]> {
    fields(b)?.into_iter().find(|f| f.0 == number).map(|f| f.2)
}

/// Field 11 (status) → 2 (custom status) → 1 (text).
pub fn custom_status(settings: &[u8]) -> Option<String> {
    let text = child(child(child(settings, 11)?, 2)?, 1)?;
    Some(String::from_utf8_lossy(text).into_owned())
}
