*** Settings ***
Variables    ../../../data files/config.py
*** Variables ***

*** Test Cases ***
22_dynamic_import_vars_static_dict
    Import Resource    ../${PATHS}[resource]
    Shared Action
