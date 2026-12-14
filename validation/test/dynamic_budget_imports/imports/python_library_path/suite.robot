*** Settings ***
Library    feeder.py

*** Test Cases ***
python_library_path
    ${name}    Get Library Filename
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
