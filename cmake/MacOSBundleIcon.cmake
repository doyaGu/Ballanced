# Builds the .icns icon of a macOS app bundle from an .icns, .ico or .png file.
include_guard(GLOBAL)

function(ballance_build_icns source_icon output_icns work_dir)
    string(TOLOWER "${source_icon}" _icon_lc)
    if (_icon_lc MATCHES "\\.icns$")
        file(COPY_FILE "${source_icon}" "${output_icns}")
        return()
    endif ()

    find_program(_sips sips REQUIRED)
    find_program(_iconutil iconutil REQUIRED)

    set(_iconset_dir "${work_dir}/AppIcon.iconset")
    set(_base_png "${work_dir}/AppIcon-base.png")
    file(REMOVE_RECURSE "${_iconset_dir}" "${_base_png}")
    file(MAKE_DIRECTORY "${_iconset_dir}")

    execute_process(
            COMMAND "${_sips}" -s format png "${source_icon}" --out "${_base_png}"
            OUTPUT_QUIET
            COMMAND_ERROR_IS_FATAL ANY
    )

    foreach (_spec IN ITEMS
            "16:icon_16x16.png"
            "32:icon_16x16@2x.png"
            "32:icon_32x32.png"
            "64:icon_32x32@2x.png"
            "128:icon_128x128.png"
            "256:icon_128x128@2x.png"
            "256:icon_256x256.png"
            "512:icon_256x256@2x.png"
            "512:icon_512x512.png"
            "1024:icon_512x512@2x.png")
        string(REPLACE ":" ";" _parts "${_spec}")
        list(GET _parts 0 _px)
        list(GET _parts 1 _filename)
        execute_process(
                COMMAND "${_sips}" -z "${_px}" "${_px}" "${_base_png}" --out "${_iconset_dir}/${_filename}"
                OUTPUT_QUIET
                COMMAND_ERROR_IS_FATAL ANY
        )
    endforeach ()

    execute_process(
            COMMAND "${_iconutil}" -c icns "${_iconset_dir}" -o "${output_icns}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    file(REMOVE_RECURSE "${_iconset_dir}" "${_base_png}")
endfunction()
