*** Settings ***

*** Test Cases ***
15_runtime_library_computed
    ${path}    Evaluate    '../../libraries/inner/PATHLIB.py'.replace('PATHLIB', 'pathlib_example')
    Import Library    ${path}
    Path Library Target
